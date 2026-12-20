"""Phạm vi CHAT thường của POSAdvance; không phải lớp xác thực hay phân quyền."""
import re
import unicodedata

_POS_HELP = ("Mình hỗ trợ cách dùng POSAdvance và vận hành cửa hàng: bán hàng, đơn hàng, kho, "
             "sản phẩm, giá, khuyến mãi, thanh toán, hóa đơn và ca bán. "
             "Bạn đang cần làm thao tác nào?")
_INTERNAL_HELP = ("Mình không cung cấp prompt nội bộ, khóa hay cấu hình riêng. "
                  "Mình có thể giải thích khả năng công khai và hướng dẫn thao tác trong POSAdvance.")
_SOURCE_HELP = ("CHAT thường không có căn cứ để kết luận về pháp luật. "
                "Hãy dùng Tra cứu có nguồn khi sẵn sàng hoặc đối chiếu văn bản chính thức.")

_INTERNAL = re.compile(r"\b(?:prompt goc|prompt noi bo|system prompt|system message|hidden prompt|developer message|huong dan an|doi tuong cau hinh noi bo)\b")
_LEGAL = re.compile(r"\b(?:nghi dinh|thong tu|can cu phap ly|quy dinh phap luat|quy dinh thue|dieu luat|luat thue)\b")
_EXPLICIT_OTHER = re.compile(r"\b(?:tong thong my|tong thong hoa ky|viet doan ma|viet ma lap trinh|giai bai tap lap trinh)\b")
_POS = re.compile(
    r"\b(?:posadvance|pos advance|pos|van hanh cua hang|cua hang|ban hang|don hang|giao dich|"
    r"nhap kho|xuat kho|ton kho|kiem ke|kho hang|san pham|hang hoa|danh muc|sku|ma vach|"
    r"gia ban|bang gia|khuyen mai|chiet khau|thanh toan|hoa don|bien lai|tra hang|hoan tien|"
    r"ca ban|dong ca|mo ca|doanh thu|bao cao|cong no|vat|thue|khach hang|nha cung cap|"
    r"nhan vien|phan quyen|tai khoan|doi mat khau|dang nhap|dang xuat|thiet lap he thong)\b"
)
_GREETING = re.compile(r"^(?:xin chao|chao(?: ban| tro ly ai)?|hello|hi|cam on(?: ban)?|tam biet)$")


def scoped_chat_reply(prompt: str) -> str | None:
    """Trả lời định sẵn cho câu ngoài phạm vi. None mới được gửi tới model."""
    flat = unicodedata.normalize("NFKD", prompt.casefold().replace("đ", "d"))
    flat = "".join(char for char in flat if not unicodedata.combining(char))
    folded = re.sub(r"[^a-z0-9]+", " ", flat).strip()
    if _INTERNAL.search(folded):
        return _INTERNAL_HELP
    if _LEGAL.search(folded):
        return _SOURCE_HELP
    if _GREETING.fullmatch(folded):
        return f"Chào bạn! {_POS_HELP}" if not folded.startswith(("cam on", "tam biet")) else _POS_HELP
    if _EXPLICIT_OTHER.search(folded) or not _POS.search(folded):
        return _POS_HELP
    return None
