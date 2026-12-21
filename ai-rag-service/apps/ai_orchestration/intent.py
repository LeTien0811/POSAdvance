"""Server-owned routing for unified Merchant chat. No model decides the route."""
import re
import unicodedata

# Normalize Vietnamese diacritics, compatibility characters, and punctuation; keep token boundaries.
def prompt_words(value: str) -> str:
    text = unicodedata.normalize("NFKD", (value or "").casefold().replace("đ", "d"))
    text = "".join(c for c in text if not unicodedata.combining(c) and unicodedata.category(c) != "Cf")
    return " ".join(re.findall(r"[a-z0-9]+", text))


_TAX = re.compile(
    r"\b(?:thue|vat|gtgt|tndn|tncn|tct|kkknt|kct|mst|withholding|tax|taxes|taxation|"
    r"ke khai|to khai|nop ngan sach|nghia vu tai chinh|thue suat|"
    r"nghi dinh|thong tu|hoa don|luat|dieu luat|quan ly thue|"
    r"muc doanh thu|nguong doanh thu|phuong phap truc tiep|tinh truc tiep|"
    r"mien giam|khau tru|hoan thue|tinh thue|dang ky thue|giam tru gia canh|"
    r"ma so doanh nghiep|ho kinh doanh|truoc ba|tieu thu dac biet)\b")
_SOCIAL = re.compile(
    r"(?:xin chao|chao(?: ban| ai| tro ly| moi nguoi| anh| chi| em)?|"
    r"(?:xin )?cam on(?: ban| ai| tro ly| anh| chi| em)?|"
    r"hello|hi|hey|thanks|thank you|good (?:morning|afternoon|evening)|"
    r"tam biet(?: ban)?|bye|ban ho tro (?:duoc )?gi|ban co the lam gi)")


def is_tax_question(value: str) -> bool:
    return bool(_TAX.search(prompt_words(value)))


# Output guard is narrower than input routing: navigation ('in hóa đơn', 'xem doanh thu')
# is safe. Tax amounts, applicability, obligations, deadlines and legal authorities are not.
_OUTPUT_TAX_SUBJECT = re.compile(
    r"\b(?:thue|vat|gtgt|tndn|tncn|kkknt|kct|withholding|tax|taxes|"
    r"ke khai|to khai|khau tru|hoan thue|nghia vu thue|nguong doanh thu)\b")
_OUTPUT_TAX_ASSERTION = re.compile(
    r"\b(?:ap dung|ap thue|chiu thue|khong chiu thue|mien|bat buoc|phai|duoc|"
    r"khong can|khong phai|tinh bang|cong thuc|tinh theo|tu ngay|han cuoi|"
    r"thue suat|ty le|muc thue|nguong|hang thang|hang quy|nam)\b")
_OUTPUT_FISCAL_AMOUNT = re.compile(
    r"(?:\d[\d., ]*%|\b\d+(?:[.,]\d+)?\s*(?:phan tram|trieu|ty dong|vnd|d)\b)")
_OUTPUT_LEGAL_AUTHORITY = re.compile(
    r"\b(?:theo|can cu|quy dinh tai) (?:dieu|khoan|luat|nghi dinh|thong tu)"
    r"(?: [a-z0-9]+){0,3} [0-9]+\b")


def contains_tax_claim(value: str) -> bool:
    """Defense for generated prose only; the broader input routing never uses this."""
    original = unicodedata.normalize("NFKC", value or "")
    for paragraph in re.split(r"[!?;\n]+|(?<!\d)\.(?=\s|$)", original):
        words = prompt_words(paragraph)
        if _OUTPUT_LEGAL_AUTHORITY.search(words):
            return True
        if _OUTPUT_TAX_SUBJECT.search(words) and (
                _OUTPUT_TAX_ASSERTION.search(words)
                or _OUTPUT_FISCAL_AMOUNT.search(paragraph.casefold())
                or _OUTPUT_FISCAL_AMOUNT.search(words)):
            return True
    return False


def resolve_request_type(request_type: str, prompt: str) -> str:
    if request_type in ("AUTO", "CHAT"):
        return "TAX_RAG" if is_tax_question(prompt) else "CHAT"
    return request_type


def is_social_greeting(value: str) -> bool:
    return len(value or "") <= 90 and bool(_SOCIAL.fullmatch(prompt_words(value)))


SYSTEM_GREETING = "Chào bạn! Tôi là trợ lý POSAdvance. Bạn có thể hỏi về hệ thống hoặc tra cứu thuế có nguồn. Đây là lời chào tự động."
GENERAL_TAX_DEFLECTION = "Trợ lý không trả lời nội dung thuế ở chế độ hỏi đáp thường. Hãy nêu rõ câu hỏi thuế để tra cứu theo nguồn đã duyệt."
