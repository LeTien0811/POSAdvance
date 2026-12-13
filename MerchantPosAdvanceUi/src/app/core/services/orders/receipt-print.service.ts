import { Injectable, inject, DOCUMENT } from '@angular/core';

/**
 * Danh sách thẻ HTML được phép xuất hiện trong bản in phiếu bán hàng (Strict Allowlist).
 * Mọi thẻ nguy hiểm (script, svg, math, object, embed, iframe, form, link, meta, base...)
 * đều bị loại bỏ hoàn toàn trước khi đưa vào iframe in ấn.
 */
const ALLOWED_TAGS = new Set([
  'SECTION',
  'DIV',
  'H1',
  'H2',
  'H3',
  'H4',
  'P',
  'STRONG',
  'B',
  'EM',
  'I',
  'SPAN',
  'UL',
  'OL',
  'LI',
  'BR',
  'HR',
  'TABLE',
  'THEAD',
  'TBODY',
  'TFOOT',
  'TR',
  'TH',
  'TD',
  'BUTTON',
  'A',
]);

/** Print only Angular-rendered text in an isolated frame, never the dashboard. */
@Injectable({ providedIn: 'root' })
export class ReceiptPrintService {
  private readonly document = inject(DOCUMENT);
  private frame?: HTMLIFrameElement;

  print(content: HTMLElement, width: 58 | 80): void {
    if (width !== 58 && width !== 80) throw new Error('INVALID_PAPER_SIZE');
    if (!content || !(content instanceof HTMLElement)) throw new Error('INVALID_CONTENT');

    this.frame?.remove();
    const frame = this.document.createElement('iframe');
    frame.title = 'Phiếu bán hàng';
    frame.setAttribute('aria-hidden', 'true');
    // Hạn chế sandbox tối đa: cho phép mở hộp thoại in (allow-modals) và truy cập DOM cùng nguồn (allow-same-origin).
    // Tuyệt đối không bật allow-scripts để vô hiệu hóa toàn bộ Javascript engine trong iframe.
    frame.setAttribute('sandbox', 'allow-modals allow-same-origin');
    frame.style.cssText = 'position:fixed;width:1px;height:1px;left:-10000px;top:0;border:0';
    this.document.body.appendChild(frame);
    this.frame = frame;

    const doc = frame.contentDocument;
    const target = frame.contentWindow;
    if (!doc || !target) {
      frame.remove();
      throw new Error('PRINT_UNAVAILABLE');
    }

    // 1. Content Security Policy (CSP) siêu nghiêm ngặt: chặn hoàn toàn script, object, base-uri, network fetch
    const csp = doc.createElement('meta');
    csp.httpEquiv = 'Content-Security-Policy';
    csp.content =
      "default-src 'none'; style-src 'unsafe-inline'; script-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';";
    doc.head.appendChild(csp);

    // 2. Định kiểu trang in cho khổ 58mm hoặc 80mm
    const style = doc.createElement('style');
    style.textContent = `@page { size: ${width}mm auto; margin: 2mm; } body { margin: 0; font: 11px/1.4 sans-serif; color: #000; }
      section { width: ${width - 4}mm; box-sizing: border-box; overflow-wrap: anywhere; } h2 { font-size: 15px; }
      .receipt-line { border-top: 1px dashed #777; padding: 6px 0; } .receipt-total { font-weight: bold; }
      ul { padding-left: 14px; } button { display: none; }`;
    doc.head.appendChild(style);
    doc.title = 'Phiếu bán hàng';

    // 3. Khử độc sâu DOM dựa trên allowlist cấu trúc (Structural Allowlist Sanitizer)
    const sanitizedBody = this.sanitizeElement(content);
    if (sanitizedBody) {
      doc.body.appendChild(sanitizedBody);
    }

    target.addEventListener(
      'afterprint',
      () => {
        frame.remove();
        if (this.frame === frame) this.frame = undefined;
      },
      { once: true },
    );

    try {
      target.focus();
      target.print();
    } catch (error) {
      frame.remove();
      throw error;
    }
  }

  /**
   * Khử độc sâu cây DOM:
   * - Chỉ cho phép các thẻ nằm trong ALLOWED_TAGS; loại bỏ hoàn toàn script, svg, math, iframe, object, embed...
   * - Chỉ giữ các thuộc tính an toàn: class, role, aria-label, aria-hidden, style (đã lọc sạch url/javascript).
   * - Xóa toàn bộ on*, data-*, href có javascript:/data:, action, formaction, src, srcdoc.
   */
  public sanitizeElement(node: Node): Node | null {
    if (node.nodeType === Node.TEXT_NODE) {
      return node.cloneNode(false);
    }

    if (node.nodeType === Node.ELEMENT_NODE) {
      const el = node as HTMLElement;
      const tagName = el.tagName.toUpperCase();

      // Loại bỏ hoàn toàn nếu tag không nằm trong Allowlist
      if (!ALLOWED_TAGS.has(tagName)) {
        return null;
      }

      // Tạo element sạch
      const cleanEl = el.ownerDocument.createElement(tagName.toLowerCase());

      for (const attr of Array.from(el.attributes)) {
        const name = attr.name.toLowerCase();
        const val = attr.value.trim().toLowerCase();

        // Chặn tất cả thuộc tính sự kiện inline
        if (name.startsWith('on')) {
          continue;
        }

        // Chặn các URL nguy hiểm
        if (val.startsWith('javascript:') || val.startsWith('vbscript:') || val.startsWith('data:')) {
          continue;
        }

        // Chặn các thuộc tính nhúng nguồn
        if (name === 'src' || name === 'srcdoc' || name === 'action' || name === 'formaction') {
          continue;
        }

        // Kiểm tra an toàn cho style inline (chống CSS url injection, expression, @import)
        if (name === 'style') {
          if (
            val.includes('url(') ||
            val.includes('expression(') ||
            val.includes('javascript:') ||
            val.includes('@import') ||
            val.includes('-moz-binding') ||
            val.includes('behavior:')
          ) {
            continue;
          }
          cleanEl.setAttribute('style', attr.value);
          continue;
        }

        // Chỉ sao chép các thuộc tính an toàn đã được kiểm định
        if (name === 'class') {
          cleanEl.className = attr.value;
        } else if (name === 'role') {
          cleanEl.setAttribute('role', attr.value);
        } else if (name === 'aria-label') {
          cleanEl.setAttribute('aria-label', attr.value);
        } else if (name === 'aria-hidden') {
          cleanEl.setAttribute('aria-hidden', attr.value);
        } else if (name === 'colspan' || name === 'rowspan') {
          cleanEl.setAttribute(name, attr.value);
        }
      }

      // Đệ quy khử độc các node con
      for (const child of Array.from(el.childNodes)) {
        const cleanChild = this.sanitizeElement(child);
        if (cleanChild) {
          cleanEl.appendChild(cleanChild);
        }
      }

      return cleanEl;
    }

    return null;
  }
}
