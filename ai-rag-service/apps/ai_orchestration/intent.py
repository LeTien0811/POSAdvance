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


def resolve_request_type(request_type: str, prompt: str) -> str:
    if request_type in ("AUTO", "CHAT"):
        return "TAX_RAG" if is_tax_question(prompt) else "CHAT"
    return request_type


def is_social_greeting(value: str) -> bool:
    return len(value or "") <= 90 and bool(_SOCIAL.fullmatch(prompt_words(value)))


SYSTEM_GREETING = "Chào bạn! Tôi là trợ lý POSAdvance. Bạn có thể hỏi về hệ thống hoặc tra cứu thuế có nguồn. Đây là lời chào tự động."
GENERAL_TAX_DEFLECTION = "Trợ lý không trả lời nội dung thuế ở chế độ hỏi đáp thường. Hãy nêu rõ câu hỏi thuế để tra cứu theo nguồn đã duyệt."
