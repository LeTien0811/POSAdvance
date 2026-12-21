import { assistantTextBlocks, presentAnswer } from './ai-answer-presentation';

const citations = [
  { index: 1, legalRevisionId: 'revision-1', legalSectionId: 'section-1', citationLabel: 'Văn bản số 1', sourceUrl: 'https://example.gov.vn/1' },
  { index: 2, legalRevisionId: 'revision-2', legalSectionId: 'section-2', citationLabel: 'Văn bản số 2', sourceUrl: 'javascript:alert(1)' },
  { index: 3, legalRevisionId: 'revision-3', legalSectionId: 'section-3', citationLabel: 'Văn bản số 3', sourceUrl: 'https://example.gov.vn/3' },
];

describe('AI answer presentation', () => {
  it('renders ordinary chat as plain text without legal citations', () => {
    expect(presentAnswer({ requestType: 'CHAT', responseKind: 'GENERAL', text: 'clear [1]', citations }))
      .toEqual({ kind: 'chat', text: 'clear [1]' });
    expect(presentAnswer({ text: 'legacy CHAT', citations: [] })).toEqual({ kind: 'chat', text: 'legacy CHAT' });
  });

  it('lists only verified cited items, once, with only safe web links', () => {
    expect(presentAnswer({
      requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PASS', indexReleaseId: 'release-1',
      text: 'Căn cứ [2], [1] và [1]', citations,
    })).toEqual({
      kind: 'grounded', text: 'Căn cứ [2], [1] và [1]',
      sources: [
        { index: 1, label: 'Văn bản số 1', href: 'https://example.gov.vn/1' },
        { index: 2, label: 'Văn bản số 2', href: null },
      ],
    });
  });

  it('fails closed for malformed, unstamped, or ambiguously referenced RAG results', () => {
    const stamped = {
      requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PASS',
      indexReleaseId: 'published-release', text: 'Trích đoạn [1]', citations: [citations[0]],
    };
    expect(presentAnswer({ ...stamped, text: null })).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...stamped, responseKind: undefined })).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...stamped, indexReleaseId: null })).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...stamped, citations: [{ ...citations[0], legalSectionId: null }] })).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...stamped, citations: [citations[0], { ...citations[0], sourceUrl: 'https://elsewhere.test/1' }] }))
      .toEqual({ kind: 'insufficient' });
  });

  it('never displays partial claims or their sources without a complete validation PASS', () => {
    expect(presentAnswer({
      requestType: 'TAX_RAG', responseKind: 'GROUNDED', validationStatus: 'PARTIAL',
      indexReleaseId: 'published-release', text: 'Một phần [1] và [2]', citations,
    })).toEqual({ kind: 'insufficient' });
  });

  it('suppresses candidate text for missing or inconsistent evidence', () => {
    const unproven = { text: 'Dự đoán [4]', citations };
    expect(presentAnswer({ ...unproven, responseKind: 'INSUFFICIENT_EVIDENCE' })).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...unproven, validationStatus: 'PASS' }, 'TAX_RAG')).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...unproven, requestType: 'CHAT' }, 'TAX_RAG')).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...unproven, text: 'Dự đoán [1]' }, 'TAX_RAG')).toEqual({ kind: 'insufficient' });
    expect(presentAnswer({ ...unproven, responseKind: 'GROUNDED', validationStatus: 'PASS' })).toEqual({ kind: 'insufficient' });
  });
});

describe('assistantTextBlocks', () => {
  it('tách code fence, chỉ trả văn bản và không tạo HTML', () => {
    const fence = String.fromCharCode(96).repeat(3);
    expect(assistantTextBlocks('Ví dụ:\n' + fence + 'cpp\n#include <iostream>\n' + fence + '\n<img src=x>')).toEqual([
      { kind: 'text', content: 'Ví dụ:' },
      { kind: 'code', content: '#include <iostream>' },
      { kind: 'text', content: '<img src=x>' },
    ]);
  });
});
