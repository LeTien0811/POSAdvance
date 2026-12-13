package com.posadvance.platform.document.internal.einvoice;

import com.posadvance.platform.common.exception.BusinessException;

/**
 * Vòng đời hóa đơn điện tử DEC-12: optional/manual/connected/test cô lập.
 * Không tạo trạng thái đã phát hành giả: CONNECTED cần bằng chứng provider,
 * MANUAL cần số hóa đơn ngoài + bằng chứng, TEST không bao giờ là hóa đơn thật.
 * Nghĩa vụ điều chỉnh vẫn được theo dõi khi chứng từ nguồn thay đổi.
 */
public final class EInvoiceLifecycle {

    private EInvoiceLifecycle() {}

    public enum Mode { OPTIONAL_OFF, MANUAL, CONNECTED, TEST }
    public enum State { NOT_REQUIRED, DRAFT, PENDING_PROVIDER, ISSUED, ISSUED_MANUAL, TEST_ONLY,
                        CORRECTION_REQUIRED, CORRECTED, CANCELLED }

    public record Evidence(String providerReference, String externalInvoiceNumber, String evidenceReference) {}

    public static State initialState(Mode mode) {
        return switch (mode) {
            case OPTIONAL_OFF -> State.NOT_REQUIRED;
            case TEST -> State.TEST_ONLY;
            case MANUAL, CONNECTED -> State.DRAFT;
        };
    }

    public static State markIssued(Mode mode, State current, Evidence evidence) {
        if (mode == Mode.TEST || current == State.TEST_ONLY) {
            throw new BusinessException("EINVOICE_TEST_ISOLATED: Hóa đơn test không được phát hành thật");
        }
        if (mode == Mode.OPTIONAL_OFF) {
            throw new BusinessException("EINVOICE_NOT_REQUIRED: Chế độ hóa đơn đang tắt");
        }
        if (current != State.DRAFT && current != State.PENDING_PROVIDER) {
            throw new BusinessException("EINVOICE_STATE_INVALID: Trạng thái không cho phép phát hành");
        }
        if (mode == Mode.CONNECTED) {
            if (evidence == null || blank(evidence.providerReference()) || blank(evidence.evidenceReference())) {
                throw new BusinessException("EINVOICE_PROVIDER_EVIDENCE_REQUIRED: Thiếu bằng chứng provider/CQT, không đánh dấu đã phát hành");
            }
            return State.ISSUED;
        }
        if (evidence == null || blank(evidence.externalInvoiceNumber()) || blank(evidence.evidenceReference())) {
            throw new BusinessException("EINVOICE_MANUAL_EVIDENCE_REQUIRED: Hóa đơn thủ công cần số ngoài và bằng chứng XML/PDF");
        }
        return State.ISSUED_MANUAL;
    }

    /** Nguồn thay đổi sau phát hành -> nghĩa vụ điều chỉnh, không sửa lặng hóa đơn cũ. */
    public static State requireCorrection(State current) {
        if (current == State.ISSUED || current == State.ISSUED_MANUAL) {
            return State.CORRECTION_REQUIRED;
        }
        throw new BusinessException("EINVOICE_CORRECTION_NOT_APPLICABLE: Chỉ hóa đơn đã phát hành mới cần điều chỉnh");
    }

    public static State markCorrected(State current, Evidence correctionEvidence) {
        if (current != State.CORRECTION_REQUIRED) {
            throw new BusinessException("EINVOICE_STATE_INVALID: Không có nghĩa vụ điều chỉnh đang mở");
        }
        if (correctionEvidence == null || blank(correctionEvidence.evidenceReference())) {
            throw new BusinessException("EINVOICE_CORRECTION_EVIDENCE_REQUIRED: Điều chỉnh cần bằng chứng");
        }
        return State.CORRECTED;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
