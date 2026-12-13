import { TestBed } from '@angular/core/testing';
import { ReceiptPrintService } from './receipt-print.service';

describe('Receipt isolated print DOM security regression', () => {
  let print: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    print = vi.fn();
    const append = document.body.appendChild.bind(document.body);
    vi.spyOn(document.body, 'appendChild').mockImplementation(<T extends Node>(node: T): T => {
      const result = append(node);
      if (node instanceof HTMLIFrameElement) {
        Object.defineProperty(node.contentWindow, 'print', { value: print, configurable: true });
      }
      return result;
    });
  });

  afterEach(() => {
    document.querySelectorAll('iframe').forEach((f) => f.remove());
    vi.restoreAllMocks();
  });

  for (const width of [58, 80] as const) {
    it(`prints only the receipt at ${width}mm and cleans up after the dialog`, () => {
      const receipt = document.createElement('section');
      receipt.textContent = 'Persisted receipt 16000';
      const service = TestBed.inject(ReceiptPrintService);
      service.print(receipt, width);
      const frame = document.querySelector('iframe')!;

      expect(frame.contentDocument!.head.textContent).toContain(`${width}mm`);
      expect(frame.contentDocument!.body.textContent).toBe('Persisted receipt 16000');
      expect(print).toHaveBeenCalledTimes(1);
      frame.contentWindow!.dispatchEvent(new Event('afterprint'));
      expect(document.querySelector('iframe')).toBeNull();
    });
  }

  it('cleans up when the print dialog fails and does not report success', () => {
    print.mockImplementation(() => {
      throw new Error('dialog blocked');
    });
    expect(() => TestBed.inject(ReceiptPrintService).print(document.createElement('section'), 80)).toThrow('dialog blocked');
    expect(document.querySelector('iframe')).toBeNull();
  });

  it('strips active script tags and inline on-event handlers before appending to iframe', () => {
    const maliciousSection = document.createElement('section');
    maliciousSection.innerHTML =
      '<p>Normal text</p><script>alert("hack")</script><button onclick="exploit()">Click</button><a href="javascript:attack()">Link</a>';
    const service = TestBed.inject(ReceiptPrintService);
    service.print(maliciousSection, 80);
    const frame = document.querySelector('iframe')!;
    expect(frame.contentDocument!.querySelector('script')).toBeNull();
    const button = frame.contentDocument!.querySelector('button')!;
    expect(button.hasAttribute('onclick')).toBe(false);
    const a = frame.contentDocument!.querySelector('a')!;
    expect(a.hasAttribute('href')).toBe(false);
  });

  it('rejects unsupported paper width', () => {
    const service = TestBed.inject(ReceiptPrintService);
    expect(() => service.print(document.createElement('section'), 100 as any)).toThrow('INVALID_PAPER_SIZE');
  });

  it('strips dangerous SVG and MathML elements from print DOM', () => {
    const maliciousSection = document.createElement('section');
    maliciousSection.innerHTML = `
      <p>Store Receipt</p>
      <svg onload="alert('svg-onload')"><script>alert('svg-script')</script></svg>
      <math><mtext>MathML payload</mtext></math>
      <object data="malicious.swf"></object>
      <embed src="malicious.pdf">
      <iframe srcdoc="<script>alert('iframe')</script>"></iframe>
    `;
    const service = TestBed.inject(ReceiptPrintService);
    service.print(maliciousSection, 58);
    const frame = document.querySelector('iframe')!;
    expect(frame.contentDocument!.querySelector('svg')).toBeNull();
    expect(frame.contentDocument!.querySelector('math')).toBeNull();
    expect(frame.contentDocument!.querySelector('object')).toBeNull();
    expect(frame.contentDocument!.querySelector('embed')).toBeNull();
    // Khong co iframe long nhau ben trong document
    expect(frame.contentDocument!.body.querySelector('iframe')).toBeNull();
    expect(frame.contentDocument!.body.textContent).toContain('Store Receipt');
  });

  it('sanitizes dangerous inline style injections (CSS url, expression, javascript)', () => {
    const maliciousSection = document.createElement('section');
    maliciousSection.innerHTML = `
      <div style="background-image: url('javascript:alert(1)'); color: red;">Injected CSS URL</div>
      <p style="behavior: url(xss.htc); width: 100%;">Behavior CSS</p>
      <span style="font-weight: bold; text-align: center;">Safe Style</span>
    `;
    const service = TestBed.inject(ReceiptPrintService);
    service.print(maliciousSection, 80);
    const frame = document.querySelector('iframe')!;
    const div = frame.contentDocument!.querySelector('div')!;
    // style co url() nguy hiem bi xoa bo
    expect(div.hasAttribute('style')).toBe(false);
    const p = frame.contentDocument!.querySelector('p')!;
    expect(p.hasAttribute('style')).toBe(false);
    const span = frame.contentDocument!.querySelector('span')!;
    expect(span.getAttribute('style')).toBe('font-weight: bold; text-align: center;');
  });

  it('configures strict Content Security Policy meta tag and iframe sandbox', () => {
    const receipt = document.createElement('section');
    receipt.innerHTML = '<p>Order ORD-1234</p>';
    const service = TestBed.inject(ReceiptPrintService);
    service.print(receipt, 80);
    const frame = document.querySelector('iframe')!;

    // Kiem tra sandbox
    expect(frame.getAttribute('sandbox')).toBe('allow-modals allow-same-origin');

    // Kiem tra CSP meta
    const meta = frame.contentDocument!.querySelector('meta[http-equiv="Content-Security-Policy"]');
    expect(meta).not.toBeNull();
    const cspContent = meta!.getAttribute('content')!;
    expect(cspContent).toContain("script-src 'none'");
    expect(cspContent).toContain("object-src 'none'");
    expect(cspContent).toContain("default-src 'none'");
  });
});
