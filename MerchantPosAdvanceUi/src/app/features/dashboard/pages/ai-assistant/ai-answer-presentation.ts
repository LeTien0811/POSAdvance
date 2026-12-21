import type { AiCitation, AiRequestMode } from '../../../../core/services/ai/ai-assistant.service';

export interface DisplayCitation {
  readonly index: number;
  readonly label: string;
  readonly href: string | null;
}

export type DisplayAnswer =
  | { readonly kind: 'chat'; readonly text: string; readonly systemGreeting?: true }
  | { readonly kind: 'insufficient' }
  | { readonly kind: 'grounded'; readonly text: string; readonly sources: readonly DisplayCitation[] };

interface AnswerEvidence {
  readonly text: string | null;
  readonly requestType?: string;
  readonly validationStatus?: string | null;
  readonly responseKind?: string;
  readonly answerOrigin?: string;
  readonly indexReleaseId?: string | null;
  readonly citations?: readonly AiCitation[];
}

function safeCitationUrl(raw: string | undefined): string | null {
  if (typeof raw !== 'string') return null;
  try {
    const url = new URL(raw);
    return (url.protocol === 'https:' || url.protocol === 'http:') && !url.username && !url.password
      ? url.href : null;
  } catch {
    return null;
  }
}

/** Chỉ kết quả TAX_RAG được kiểm chứng và có tham chiếu hợp lệ mới hiện khối nguồn. */
export function presentAnswer(input: AnswerEvidence, fallback?: AiRequestMode): DisplayAnswer {
  const type = input.requestType ?? fallback;
  if (fallback && input.requestType && fallback !== input.requestType) return { kind: 'insufficient' };
  if (input.responseKind === 'INSUFFICIENT_EVIDENCE' || input.validationStatus === 'INSUFFICIENT_EVIDENCE') {
    return { kind: 'insufficient' };
  }
  if (type !== 'TAX_RAG' && input.responseKind !== 'GROUNDED') {
    if (!type && !input.responseKind && input.citations?.length) return { kind: 'insufficient' };
    return typeof input.text === 'string' ? {
      kind: 'chat', text: input.text,
      ...(type === 'CHAT' && input.responseKind === 'GENERAL' && input.answerOrigin === 'SYSTEM_GREETING'
        ? { systemGreeting: true as const } : {}),
    } : { kind: 'insufficient' };
  }
  if (type !== 'TAX_RAG' || input.responseKind !== 'GROUNDED' || input.validationStatus !== 'PASS'
    || typeof input.indexReleaseId !== 'string' || !input.indexReleaseId.trim()
    || typeof input.text !== 'string' || !input.text.trim()) return { kind: 'insufficient' };

  const used = new Set(Array.from(input.text.matchAll(/\[(\d+)\]/g), match => Number(match[1])));
  const sources = new Map<number, DisplayCitation>();
  for (const citation of Array.isArray(input.citations) ? input.citations : []) {
    if (!citation || !Number.isSafeInteger(citation.index) || citation.index < 1 || !used.has(citation.index)
      || typeof citation.legalRevisionId !== 'string' || !citation.legalRevisionId.trim()
      || typeof citation.legalSectionId !== 'string' || !citation.legalSectionId.trim()) continue;
    if (sources.has(citation.index)) return { kind: 'insufficient' };
    sources.set(citation.index, {
      index: citation.index,
      label: typeof citation.citationLabel === 'string' && citation.citationLabel.trim()
        ? citation.citationLabel.trim() : 'Nguồn pháp lý đã kiểm duyệt',
      href: safeCitationUrl(citation.sourceUrl),
    });
  }
  if (!used.size || [...used].some(index => !sources.has(index))) return { kind: 'insufficient' };
  return { kind: 'grounded', text: input.text, sources: [...sources.values()].sort((a, b) => a.index - b.index) };
}

export interface AssistantTextBlock {
  readonly kind: 'text' | 'code';
  readonly content: string;
}

/** Giữ markdown khác dưới dạng chữ; đoạn code chỉ hiển thị, không bao giờ chạy hay chèn HTML. */
export function assistantTextBlocks(value: string): AssistantTextBlock[] {
  const blocks: AssistantTextBlock[] = [];
  const fences = /^[ \t]*\x60{3}[\w+.#-]*[ \t]*\r?\n([\s\S]*?)^[ \t]*\x60{3}[ \t]*(?:\r?\n|$)/gm;
  let start = 0;
  for (const match of value.matchAll(fences)) {
    const offset = match.index ?? 0;
    if (offset > start) blocks.push({ kind: 'text', content: value.slice(start, offset).trim() });
    blocks.push({ kind: 'code', content: match[1].replace(/\r?\n$/, '') });
    start = offset + match[0].length;
  }
  if (start < value.length) blocks.push({ kind: 'text', content: value.slice(start).trim() });
  return blocks;
}
