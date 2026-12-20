import { HttpErrorResponse } from '@angular/common/http';

/** Giá trị để UI rẽ nhánh theo code; không dùng detail thô hoặc HTML từ proxy. */
export interface MachineProblem {
  readonly status: number | null;
  readonly code: string | null;
  readonly traceId: string | null;
}

const copy: Readonly<Record<string, string>> = {
  AUTH_REQUIRED: 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.',
  FORBIDDEN: 'Bạn không có quyền thực hiện thao tác này.',
  AUTHORIZATION_UNAVAILABLE: 'Chưa xác minh được quyền. Hãy thử lại sau.',
  CHAT_DELEGATION_UNAVAILABLE: 'Dịch vụ trò chuyện chưa sẵn sàng. Hãy báo quản trị viên nếu lỗi lặp lại.',
  VALIDATION_ERROR: 'Vui lòng kiểm tra các thông tin đã nhập.',
  RESOURCE_NOT_FOUND: 'Không tìm thấy dữ liệu cần mở.',
  METHOD_NOT_ALLOWED: 'Thao tác này chưa được hỗ trợ.',
  RESOURCE_CONFLICT: 'Dữ liệu đã thay đổi. Hãy tải lại trước khi thao tác tiếp.',
  PRECONDITION_FAILED: 'Dữ liệu đã thay đổi. Hãy tải lại trước khi thao tác tiếp.',
  PAYLOAD_TOO_LARGE: 'Tệp hoặc yêu cầu vượt giới hạn cho phép.',
  QUOTA_EXCEEDED: 'Có quá nhiều yêu cầu. Vui lòng chờ một lúc.',
  UNSUPPORTED_MEDIA_TYPE: 'Định dạng tệp hoặc yêu cầu không được hỗ trợ.',
  UNSUPPORTED_SOURCE_FORMAT: 'Hãy chọn tệp TXT, Markdown hoặc PDF có lớp chữ.',
  PDF_EXTRACTION_UNAVAILABLE: 'Máy chủ chưa bật trích xuất PDF. Hãy dùng TXT/Markdown UTF-8 hoặc báo quản trị viên.',
  SOURCE_TEXT_NOT_UTF8: 'Không đọc được tệp văn bản. Hãy lưu lại với mã hóa UTF-8.',
  SOURCE_UNREADABLE: 'Không đọc được tệp. Hãy kiểm tra tệp có bị hỏng hoặc đặt mật khẩu không.',
  SOURCE_UNVERIFIED: 'Không tìm thấy nội dung chữ để nạp. Nếu là PDF scan, hãy chuyển thành bản có lớp chữ và đối chiếu bản gốc.',
  LEGAL_DOCUMENT_EXISTS: 'Văn bản cùng số hiệu và nội dung đã được nạp.',
  EFFECTIVE_DATE_INVALID: 'Ngày hết hiệu lực phải sau ngày hiệu lực.',
  FOUR_EYES_VIOLATION: 'Người tạo không thể tự duyệt. Hãy nhờ một người có quyền khác kiểm tra.',
  INVALID_REVIEW_STATE: 'Trạng thái duyệt đã thay đổi. Hãy tải lại và kiểm tra.',
  CHUNK_REVIEW_REQUIRED: 'Hãy xem các đoạn gốc và xác nhận đúng phiên bản trước khi duyệt.',
  CHUNK_REVIEW_CHANGED: 'Tập đoạn gốc đã thay đổi. Hãy tải lại và đọc lại trước khi duyệt.',
  LEGAL_EMBEDDINGS_PENDING: 'Văn bản đã duyệt nhưng chưa được tạo vector đầy đủ; chưa thể công bố.',
  LEGAL_QA_DISABLED: 'Môi trường này chưa bật hỏi thử tri thức.',
  LEGAL_QA_NOT_READY: 'Chỉ hỏi thử bản đã duyệt, có đủ vector và chưa công bố.',
  LEGAL_QA_RUNTIME_UNAVAILABLE: 'Không kết nối được bộ hỏi thử local. Hãy kiểm tra Ollama và thử lại.',
  LEGAL_INDEX_UNAVAILABLE: 'Chưa có kho tri thức đang hoạt động để tra cứu.',
  RAG_NOT_AVAILABLE: 'Tra cứu có nguồn chưa sẵn sàng. Bạn vẫn có thể trò chuyện thường.',
  INSUFFICIENT_EVIDENCE: 'Chưa tìm được đủ nguồn phù hợp để trả lời có căn cứ.',
  RESULT_NOT_READY: 'Câu trả lời chưa sẵn sàng.',
  RESULT_UNAVAILABLE: 'Không tìm thấy câu trả lời đã lưu.',
  MODEL_GENERATION_FAILED: 'AI chưa tạo được câu trả lời. Hãy thử lại sau.',
  REQUEST_DEADLINE_EXCEEDED: 'Yêu cầu đã hết thời gian chờ.',
  BLOCKED_BACKEND_ENDPOINT: 'Dịch vụ AI chưa được kết nối với cổng hệ thống.',
  SERVICE_UNAVAILABLE: 'Dịch vụ AI chưa sẵn sàng. Vui lòng thử lại sau.',
  INTERNAL_ERROR: 'Hệ thống chưa xử lý được yêu cầu. Nếu lỗi lặp lại, hãy báo quản trị viên.',
};

const codePattern = /^[A-Z][A-Z0-9_]{0,79}$/;
const tracePattern = /^[A-Za-z0-9][A-Za-z0-9._:-]{0,79}$/;

function record(value: unknown): Record<string, unknown> | null {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
    ? value as Record<string, unknown> : null;
}

export function parseMachineProblem(error: unknown): MachineProblem {
  const http = error instanceof HttpErrorResponse;
  const direct = record(error);
  const body = http ? record(error.error) : direct;
  const status = http ? error.status : body?.['status'];
  const code = body?.['code'];
  const trace = body?.['traceId'] ?? (http ? error.headers.get('X-Trace-Id') : null);
  return {
    status: typeof status === 'number' && Number.isInteger(status) && status >= 0 && status <= 599 ? status : null,
    code: typeof code === 'string' && codePattern.test(code) ? code : null,
    traceId: typeof trace === 'string' && tracePattern.test(trace) ? trace : null,
  };
}

/** Chỉ hiển thị câu chữ đã duyệt; giữ lỗi thô cho log kỹ thuật phía máy chủ. */
export function describeMachineProblem(
  error: unknown,
  fallback = 'Chưa thực hiện được thao tác AI. Vui lòng thử lại sau.',
): string {
  const { status, code } = parseMachineProblem(error);
  // Không để payload của proxy lấn át trạng thái xác thực thật của HTTP.
  if (status === 401) return copy['AUTH_REQUIRED'];
  if (status === 403 && code !== 'FOUR_EYES_VIOLATION') return copy['FORBIDDEN'];
  if (code && Object.hasOwn(copy, code)) return copy[code];
  if (status === 0) return 'Không kết nối được dịch vụ AI. Kiểm tra mạng và thử lại.';
  if (status === 429) return copy['QUOTA_EXCEEDED'];
  if (status === 503 || status === 502 || status === 504) return copy['SERVICE_UNAVAILABLE'];
  return fallback;
}
