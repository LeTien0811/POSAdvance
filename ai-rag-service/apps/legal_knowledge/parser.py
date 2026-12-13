"""Parser cấu trúc văn bản pháp lý giữ nguyên văn (KR-01, DEC-17).

Nhận diện Chương/Mục/Điều/Khoản/Điểm và bảng (markdown hoặc tab) theo đầu
dòng; mỗi section là lát cắt nguyên văn ``text[char_start:char_end]`` của
bản gốc, không chuẩn hóa/viết lại nội dung. Văn bản không có cấu trúc nhận
diện được thì thành một section DOCUMENT duy nhất — không bịa điều/khoản.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field

# Đầu dòng cấu trúc thường gặp trong văn bản quy phạm Việt Nam.
_CHAPTER = re.compile(r"^\s*(Chương|Mục|Phần)\s+([IVXLCDM\d]+)\b[.:]?\s*(.*)$",
                      re.IGNORECASE)
_ARTICLE = re.compile(r"^\s*Điều\s+(\d+[a-z]?)\b[.:]?\s*(.*)$", re.IGNORECASE)
_CLAUSE = re.compile(r"^\s*(?:Khoản\s+)?(\d{1,2})[.)]\s+\S")
_POINT = re.compile(r"^\s*(?:Điểm\s+)?([a-zđ])[.)]\s+\S", re.IGNORECASE)
_TABLE_ROW = re.compile(r"^\s*\|.*\|\s*$|^[^\n]*\t[^\n]*$")


@dataclass
class ParsedSection:
    """Một nút cấu trúc nguyên văn kèm span và chỉ số nút cha."""

    section_kind: str  # DOCUMENT|CHAPTER|ARTICLE|CLAUSE|POINT|TABLE
    citation_label: str
    heading: str
    char_start: int
    char_end: int
    parent_index: int | None = None
    verbatim_text: str = field(default="")


def _line_offsets(text: str):
    """Sinh (offset đầu dòng, nội dung dòng không gồm ký tự xuống dòng)."""
    offset = 0
    for line in text.splitlines(keepends=True):
        yield offset, line.rstrip("\r\n")
        offset += len(line)


def parse_legal_structure(text: str) -> list[ParsedSection]:
    """Tách văn bản thành section chương/điều/khoản/điểm/bảng nguyên văn.

    Khoản/điểm chỉ nhận diện bên trong một Điều (tránh nhầm danh sách số ở
    phần mở đầu thành khoản). Bảng là các dòng liên tiếp dạng ``|...|``
    hoặc chứa tab, thuộc section cha gần nhất.
    """
    source = text or ""
    if not source.strip():
        return []
    sections: list[ParsedSection] = []
    # Ngăn xếp (kind, index) để xác định cha; DOCUMENT gốc luôn ở đáy khi
    # phần mở đầu trước Điều đầu tiên có nội dung.
    stack: list[tuple[str, int]] = []
    current_article_label = ""
    in_table = False

    def open_section(kind, label, heading, start, parent_kinds):
        """Mở section mới, đóng các section anh em/ con đang mở."""
        while stack and stack[-1][0] not in parent_kinds:
            stack.pop()
        parent_index = stack[-1][1] if stack else None
        sections.append(ParsedSection(
            section_kind=kind, citation_label=label, heading=heading[:512],
            char_start=start, char_end=len(source),
            parent_index=parent_index))
        stack.append((kind, len(sections) - 1))
        return len(sections) - 1

    for offset, line in _line_offsets(source):
        stripped = line.strip()
        if not stripped:
            in_table = False
            continue
        chapter = _CHAPTER.match(line)
        article = _ARTICLE.match(line)
        is_table = bool(_TABLE_ROW.match(line)) and not article
        if chapter:
            in_table = False
            label = f"{chapter.group(1).capitalize()} {chapter.group(2)}"
            open_section("CHAPTER", label, chapter.group(3).strip(), offset, ())
            current_article_label = ""
        elif article:
            in_table = False
            current_article_label = f"Điều {article.group(1)}"
            open_section("ARTICLE", current_article_label,
                         article.group(2).strip(), offset, ("CHAPTER",))
        elif is_table:
            if not in_table:
                parent_kinds = ("CHAPTER", "ARTICLE", "CLAUSE", "DOCUMENT")
                label = (f"{current_article_label} (bảng)".strip()
                         if current_article_label else "Bảng")
                open_section("TABLE", label, "", offset, parent_kinds)
            in_table = True
        elif current_article_label and _CLAUSE.match(line):
            in_table = False
            number = _CLAUSE.match(line).group(1)
            open_section("CLAUSE", f"{current_article_label} khoản {number}",
                         "", offset, ("CHAPTER", "ARTICLE"))
        elif current_article_label and _POINT.match(line):
            in_table = False
            letter = _POINT.match(line).group(1).lower()
            open_section("POINT", f"{current_article_label} điểm {letter}",
                         "", offset, ("CHAPTER", "ARTICLE", "CLAUSE"))
        elif not sections:
            # Phần mở đầu (quốc hiệu, căn cứ...) giữ nguyên thành DOCUMENT.
            open_section("DOCUMENT", "Phần mở đầu", "", offset, ())
        else:
            in_table = False

    if not sections:  # Văn bản chỉ có khoảng trắng đã bị loại ở trên.
        return []
    # Span của section kết thúc khi section kế tiếp không phải con của nó
    # bắt đầu; tính bằng cách đóng theo thứ tự mở (pre-order).
    for index, section in enumerate(sections):
        end = len(source)
        for later in sections[index + 1:]:
            ancestor = later.parent_index
            is_descendant = False
            while ancestor is not None:
                if ancestor == index:
                    is_descendant = True
                    break
                ancestor = sections[ancestor].parent_index
            if not is_descendant:
                end = later.char_start
                break
        section.char_end = end
        section.verbatim_text = source[section.char_start:end]
    return sections


def chunk_section_verbatim(section: ParsedSection, max_chars: int = 1200):
    """Chia section thành chunk nguyên văn không chồng lấn, giữ span gốc.

    Cắt tại khoảng trắng gần nhất trước giới hạn để không đứt giữa từ; mỗi
    chunk là lát cắt đúng ``source[char_start:char_end]`` của section.
    """
    text = section.verbatim_text
    pieces = []
    start = 0
    while start < len(text):
        end = min(start + max_chars, len(text))
        if end < len(text):
            boundary = text.rfind(" ", start, end)
            if boundary > start:
                end = boundary
        piece = text[start:end]
        if piece.strip():
            pieces.append((piece, section.char_start + start,
                           section.char_start + end))
        start = end + 1 if end < len(text) and text[end] == " " else end
    return pieces
