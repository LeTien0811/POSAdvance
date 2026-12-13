export interface BankAccount {
  bankCode: string;
  bankAccountNumber: string;
  payosStatus: string;
}

export interface BankAccountPayload {
  bankCode: string;
  bankAccountNumber: string;
}

export interface PosKey {
  id: string;
  staffName: string;
  posName: string;
  secretKey: string;
  status: 'ACTIVE' | 'LOCKED';
  createdAt: Date;
}

export enum PayosStatus {
  UNLINKED = 'UNLINKED',
  PENDING_VERIFICATION = 'PENDING_VERIFICATION',
  VERIFIED = 'VERIFIED',
}
