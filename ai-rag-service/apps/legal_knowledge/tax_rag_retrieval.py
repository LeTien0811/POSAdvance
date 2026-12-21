"""Bounded Vietnamese legal retrieval: keyword shortlist, BM25 and pgvector fusion."""

from collections import Counter
from functools import reduce
from math import log1p
from operator import or_
import re
from unicodedata import normalize

from django.contrib.postgres.search import SearchQuery, SearchRank, SearchVector
from pgvector.django import CosineDistance

_MAX_VECTOR = 16
_MAX_LEXICAL = 40
_MAX_TERMS = 20
MAX_RAG_CANDIDATES = 5
MAX_PARTS = 5
_K1 = 1.2
_B = .75
_RRF_K = 12
_TOKEN = re.compile(r"[\w]+", re.UNICODE)
_STOP = frozenset(("và", "hoặc", "của", "cho", "để", "là", "theo", "có", "được", "thì", "như",
                   "nào", "thế", "gì", "ở", "với", "bao", "nhiêu", "đó", "về", "các", "những",
                   "này", "trong", "sau", "đây", "tại", "đến", "từ", "khi", "một"))
_ARTICLE = re.compile(r"\bđiều\s+(\d{1,3}[a-z]?)(?!\w)", re.IGNORECASE)
_CROSS_REF = re.compile(
    r"(?:theo|quy định tại|quy định ở|quy định của)\s+(?:điểm\s+[a-zđ]\s+)?"
    r"(?:khoản\s+\d+\s+)?điều\s+(\d{1,3}[a-z]?)(?!\w)", re.IGNORECASE,
)
_SPLIT = re.compile(
    r"[?;]+|[\r\n]+|\b(?:và|đồng thời|ngoài ra)\s*[,;:]?\s+(?="
    r"(?:hãy|cho biết|còn|vì sao|khi nào|trường hợp nào|bao nhiêu|mức nào|"
    r"có phải|có được|thế nào|như thế nào)\b)", re.IGNORECASE,
)
_ARTICLE_LIST = re.compile(r"(\bđiều\s+\d{1,3}[a-z]?\b)\s*(?:,|và)\s*(?=điều\s+\d)", re.IGNORECASE)


def _tokenize(text):
    return [t for t in _TOKEN.findall(normalize("NFKC", text).casefold()) if len(t) > 1 or t.isdigit()]


def question_parts(question):
    """Keep ordinary conjunctions intact; split clearly separate questions and explicit Điều lists."""
    pieces = [_ARTICLE_LIST.sub(r"\1;", value) for value in _SPLIT.split(question)]
    return [part.strip(" \t,-") for value in pieces for part in value.split(";") if part.strip(" \t,-")]


def article_numbers(text):
    return tuple(dict.fromkeys(match.casefold() for match in _ARTICLE.findall(text)))


def _query_terms(question):
    return list(dict.fromkeys(t for t in _tokenize(question) if t not in _STOP))[:_MAX_TERMS]


def _chunk_language(chunk):
    # Leaf chunks may omit heading/Điều from their text while keeping both in legal structure.
    return f"{chunk.section.citation_label} {chunk.section.heading} {chunk.verbatim_text}"


def _bm25(rows, terms):
    """Standard Okapi BM25 on the bounded lexical shortlist (k1=1.2, b=.75)."""
    if not rows or not terms:
        return []
    bags = [Counter(_tokenize(_chunk_language(row))) for row in rows]
    lengths = [sum(bag.values()) for bag in bags]
    average = sum(lengths) / len(lengths) or 1
    doc_freq = {term: sum(term in bag for bag in bags) for term in terms}
    inverse = {term: log1p((len(rows) - freq + .5) / (freq + .5))
               for term, freq in doc_freq.items()}
    scored = []
    for row, doc, length in zip(rows, bags, lengths):
        normalization = _K1 * (1 - _B + _B * length / average)
        score = sum(inverse[term] * doc[term] * (_K1 + 1) / (doc[term] + normalization)
                    for term in terms if doc[term])
        if score:
            scored.append((score, row))
    scored.sort(key=lambda pair: (-pair[0], pair[1].ordinal, str(pair[1].id)))
    return [row for _, row in scored]


def _lexical_rows(queryset, part):
    terms = _query_terms(part)
    if not terms:
        return []
    search = reduce(or_, (SearchQuery(term, config="simple", search_type="plain") for term in terms))
    document = SearchVector("section__citation_label", "section__heading", "verbatim_text", config="simple")
    # PostgreSQL FTS only prefilters. BM25 supplies the lexical ranking.
    shortlist = list(queryset.annotate(search_vector=document)
                     .filter(search_vector=search).annotate(fts_order=SearchRank(document, search))
                     .order_by("-fts_order", "ordinal", "id")[:_MAX_LEXICAL])
    return _bm25(shortlist, terms)


def rank_chunks(queryset, vector, parts, max_cosine_distance):
    """Fuse vector and BM25 ranks. Guarantee one eligible lead for each explicit part when possible."""
    ranked_vector = list(queryset.annotate(rag_distance=CosineDistance("dense_embedding", vector))
                         .filter(rag_distance__lte=max_cosine_distance)
                         .order_by("rag_distance", "ordinal", "id")[:_MAX_VECTOR])
    ranked_keywords = [_lexical_rows(queryset, part) for part in parts]
    scores, by_id = {}, {}
    for ranking in [ranked_vector, *ranked_keywords]:
        weight = 1.0 if ranking is ranked_vector else 1.2
        for rank, chunk in enumerate(ranking, start=1):
            by_id[chunk.id] = chunk
            scores[chunk.id] = scores.get(chunk.id, 0) + weight / (_RRF_K + rank)
    fused = sorted(by_id.values(), key=lambda row: (-scores[row.id], row.ordinal, str(row.id)))
    selected = {}

    # Reserve a lead from each independent subquestion/article before filling by fused rank.
    for part, ranking in zip(parts, ranked_keywords):
        articles = article_numbers(part)
        if articles:
            acceptable = [row for row in [*ranking, *fused]
                          if set(articles).intersection(article_numbers(row.section.citation_label))]
            if not acceptable:
                continue
            row = acceptable[0]
        elif len(parts) > 1 and ranking:
            row = ranking[0]
        else:
            continue
        selected[row.id] = row

    # At most one short hop per lead, on the same revision and eligible queryset
    # never use a draft or different corpus for a referenced Điều.
    if not selected and fused:
        selected[fused[0].id] = fused[0]
    direct = list(selected.values())
    if len(direct) < 2:
        direct.extend(row for row in fused[:2] if row.id not in selected)
    for lead in direct[:2]:
        refs = dict.fromkeys(a.casefold() for a in _CROSS_REF.findall(lead.verbatim_text))
        own = article_numbers(lead.section.citation_label)
        if len(selected) >= MAX_RAG_CANDIDATES - 1:
            break
        for article in refs:
            if article in own:
                continue
            source = (queryset.filter(revision_id=lead.revision_id,
                                      section__citation_label__iregex=rf"^Điều\s+{re.escape(article)}(?:\s|$)")
                      .order_by("ordinal", "id").first())
            if source is not None:
                selected[source.id] = source
                break

    # Preserve the best vector candidates rather than replacing them with broad
    # high-frequency lexical matches. Also reserve at least the best BM25 lead
    # for a single question (e.g. "phần mềm máy tính" is precise but short).
    for row in [*(ranked_keywords[0][:1] if len(parts) == 1 else ()), *ranked_vector[:3], *fused]:
        if len(selected) >= MAX_RAG_CANDIDATES:
            break
        selected[row.id] = row
    return list(selected.values())[:MAX_RAG_CANDIDATES]


def _phrase_text(value):
    return " ".join(normalize("NFKC", value).casefold().split())


def _general_input_payment(part):
    return all(phrase in part for phrase in ("chứng từ", "thanh toán", "khấu trừ", "đầu vào")) and not any(
        phrase in part for phrase in ("xuất khẩu", "nhập khẩu", "nước ngoài")
    )


def linked_goods_receipt_timing(parts):
    if len(parts) != 2:
        return False
    normalized = [_phrase_text(part) for part in parts]
    return (any("ghi nợ" in part and "chưa thu tiền" in part for part in normalized)
            and any("thời điểm" in part and "hàng hóa" in part for part in normalized))


def requires_full_condition(part):
    return _general_input_payment(_phrase_text(part))


_AMOUNT_REQUEST = re.compile(
    r"bao nhiêu tiền|số tiền cụ thể|(?:mức|ngưỡng) doanh thu.{0,90}(?:bao nhiêu|cụ thể)"
)
_VND_AMOUNT = re.compile(
    r"\b\d+(?:[., ]\d+)*(?:\s*(?:nghìn|ngàn|triệu|tỷ))?\s*(?:đồng|vnd|vnđ)\b"
)


# Menu/corpus terminology used for relevance, not containing tax answers or rates.
# For these conditional questions, a generic passage on the same tax is insufficient.
def required_anchors(part):
    part = _phrase_text(part)
    required = []
    if "khuyến mại" in part:
        required.append(("khuyến mại",))
    if "phần mềm" in part:
        required.append(("phần mềm",))
        if re.search(r"chịu thuế|miễn thuế|thuế suất", part):
            required.append(("chịu thuế", "miễn thuế", "thuế suất"))
    if ("thu được tiền" in part or "chưa thu tiền" in part) and ("phân biệt" in part or "thời điểm" in part or "ghi nợ" in part):
        required.append(("không phân biệt",))
        required.append(("thu được tiền", "thu tiền"))
    if "thuế suất" in part and "khác nhau" in part and "không xác định" in part:
        required.append(("thuế suất",))
        required.append(("không xác định",))
    if _AMOUNT_REQUEST.search(part) and "doanh thu" in part:
        required.append(("doanh thu",))
    if "chứng từ" in part and "thanh toán" in part:
        required.append(("chứng từ",))
        required.append(("thanh toán",))
    if _general_input_payment(part):
        required.extend((("không dùng tiền mặt",), ("mua vào",), ("trừ",)))
    if "thời điểm" in part and "hàng hóa" in part:
        required.extend((("thời điểm",), ("hàng hóa",)))
    return tuple(required)


def deduction_eligibility_kind(part):
    part = _phrase_text(part)
    if "phương pháp khấu trừ" not in part:
        return None
    if "doanh thu" in part and "bao nhiêu" in part:
        return "threshold"
    if "tự nguyện" in part and ("hộ kinh doanh" in part or "hộ, cá nhân" in part):
        return "voluntary"
    return None


def deduction_eligibility_excerpt(text, kind):
    text = _phrase_text(text)
    household_exception = re.search(r"\btrừ\s+hộ\s*,?\s*cá nhân\b", text)
    if kind == "voluntary":
        return bool(household_exception and "tự nguyện áp dụng phương pháp khấu trừ thuế" in text)
    return bool(household_exception and re.search(
        r"doanh thu (?:hằng|hàng) năm[^.;!?]{0,120}\btừ\s+" + _VND_AMOUNT.pattern + r"\s+trở lên", text
    ))


def has_anchors(evidence, part):
    text = _phrase_text(evidence)
    normalized_part = _phrase_text(part)
    if _AMOUNT_REQUEST.search(normalized_part):
        if "không chịu thuế" in normalized_part and ("không chịu thuế" not in text
                or re.search(r"trừ\s+hộ", text)):
            return False
        if not _VND_AMOUNT.search(text):
            return False
        if "doanh thu" in normalized_part and not re.search(
            r"doanh thu[^.;!?]{0,110}" + _VND_AMOUNT.pattern, text
        ):
            return False
        if "hộ" in normalized_part and "cá nhân" in normalized_part and not ("hộ" in text and "cá nhân" in text):
            return False
    if _general_input_payment(normalized_part):
        if any(phrase in text for phrase in ("xuất khẩu", "nhập khẩu", "nước ngoài")):
            return False
        if not re.search(
            r"(?:^|[;:]\s*|^[a-zđ]\)\s*)có chứng từ thanh toán không dùng tiền mặt"
            r"[^.;!?]{0,120}mua vào\s*,\s*trừ\s", text
        ):
            return False
    return all(any(variant in text for variant in group) for group in required_anchors(part))
