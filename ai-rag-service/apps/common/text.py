"""Chuẩn hóa văn bản và chia đoạn nguyên văn (chunk) dùng chung.

Chunk chỉ là biểu diễn phục vụ truy xuất, không phải nguồn sự thật (KR-01):
mỗi chunk giữ offset để trích dẫn ngược về điều/khoản/trang của bản gốc.
Giữ lại logic chunking/extraction của ứng viên vòng trước, chuyển về Common
vì legal_knowledge và document_workspace cùng dùng.
"""
from __future__ import annotations

import io
import re
import unicodedata
from dataclasses import dataclass


@dataclass
class TextChunk:
    """Một đoạn nguyên văn kèm vị trí trong văn bản gốc để trích dẫn."""

    ordinal: int
    text: str
    char_start: int
    char_end: int


class ExtractionError(Exception):
    """Không trích xuất được văn bản từ file đầu vào."""


class PdfExtractorUnavailable(ExtractionError):
    """Máy chủ không có thư viện tùy chọn để trích chữ từ PDF."""


class UnsupportedSourceFormat(ExtractionError):
    """Định dạng đầu vào chưa được hỗ trợ."""


def is_pdf_source(content_type: str, filename: str = "") -> bool:
    return (content_type or "").split(";", 1)[0].strip().lower() == "application/pdf" or filename.lower().endswith(".pdf")


def normalize_text(text: str) -> str:
    """Chuẩn hóa Unicode NFC và khoảng trắng, giữ nguyên nội dung nguyên văn."""
    normalized = unicodedata.normalize("NFC", text or "")
    return re.sub(r"[ \t]+", " ", normalized).strip()


def chunk_text(text: str, max_chars: int = 1200, overlap: int = 200) -> list[TextChunk]:
    """Chia văn bản thành chunk chồng lấn xác định (deterministic)."""
    if max_chars <= 0 or overlap < 0 or overlap >= max_chars:
        raise ValueError("Cần 0 <= overlap < max_chars")
    cleaned = (text or "").strip()
    if not cleaned:
        return []
    chunks: list[TextChunk] = []
    start, ordinal = 0, 0
    while start < len(cleaned):
        end = min(start + max_chars, len(cleaned))
        piece = cleaned[start:end].strip()
        if piece:
            chunks.append(TextChunk(ordinal=ordinal, text=piece,
                                    char_start=start, char_end=end))
            ordinal += 1
        if end >= len(cleaned):
            break
        start = end - overlap
    return chunks


def extract_text(raw: bytes, content_type: str, filename: str = "") -> str:
    """Trích văn bản txt/md trực tiếp; PDF qua pypdf tùy chọn nếu được duyệt."""
    kind = (content_type or "").lower()
    name = (filename or "").lower()
    if is_pdf_source(content_type, filename):
        try:
            from pypdf import PdfReader
            from pypdf.errors import PyPdfError
        except ImportError as exc:
            raise PdfExtractorUnavailable("Máy chủ chưa có bộ trích xuất PDF.") from exc
        try:
            reader = PdfReader(io.BytesIO(raw))
            return "\n\n".join((page.extract_text() or "") for page in reader.pages)
        except PyPdfError as exc:
            raise ExtractionError("Không đọc được nội dung PDF.") from exc
    if kind.startswith("text/") or name.endswith((".txt", ".md", ".markdown")):
        return raw.decode("utf-8", errors="strict")
    raise UnsupportedSourceFormat("Định dạng không hỗ trợ trích xuất.")
