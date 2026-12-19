export type CategoryStatus = 'ACTIVE' | 'INACTIVE' | string;
export type CategoryScope = 'SYSTEM' | 'FULL_VIEW' | 'STORE' | string;
export type CategoryView = 'MERCHANT' | 'FULL_VIEW' | 'SYSTEM' | 'STORE';
export type CategoryPurpose = 'MANAGEMENT' | 'POS';

export type CategoryAdoptionType = 'NONE' | 'COPY_ONLY' | 'SUBSCRIBED';
export type CategorySyncStatus = 'IN_SYNC' | 'PENDING_UPDATE' | 'DETACHED';
export type CategoryAdoptionMode = 'SINGLE' | 'WITH_ANCESTORS' | 'SUBTREE';
export type CategorySyncStrategy = 'COPY_ONLY' | 'SUBSCRIBE_SYNC';

export interface Category {
  id: string | number;
  code?: string;
  scope?: CategoryScope;
  merchantId?: string | number;
  storeId?: string;
  activityCode?: string;
  name: string;
  description: string;
  status?: CategoryStatus;
  sortOrder?: number;
  createdByMembershipId?: string;
  updatedByMembershipId?: string;
  createdAt?: string;
  updatedAt?: string;
  // null khi GROUP xem tab SYSTEM chưa chọn Merchant con (contract 2c).
  productCount?: string | number | null;
  categoryId?: string;
  // Cờ Backend tính theo WorkingContext; FE chỉ phản ánh.
  editable?: boolean;
  copyable?: boolean;
  statusEditable?: boolean;
  disabledReason?: string | null;
  movedProductCount?: number | null;
  sellableProductCount?: number;
  purpose?: CategoryPurpose | string;
  view?: CategoryView | string;

  // Hierarchical tree fields (WP-01 ADV-CAT)
  parentCategoryId?: string | number | null;
  parentName?: string | null;
  hierarchyPath?: string;
  level?: number;
  children?: Category[];
  isPrimary?: boolean;

  // Adoption & synchronization fields (WP-01 ADV-CAT)
  adoptionType?: CategoryAdoptionType;
  syncStatus?: CategorySyncStatus;
  sourceMerchantId?: string | null;
  sourceCategoryId?: string | null;
  version?: number;
}

export interface CategoryTreeItem extends Category {
  children: CategoryTreeItem[];
  expanded?: boolean;
}

export interface CategoryRequest {
  scope?: string;
  storeId?: string | null;
  code?: string | null;
  name: string;
  description?: string | '';
  parentCategoryId?: string | number | null;
  sortOrder?: number;
  activityCode?: string;
  status?: CategoryStatus;
  expectedVersion?: number;
}

export interface CategoryAdoptionRequest {
  sourceCategoryId: string | number;
  targetStoreId: string;
  localParentId?: string | null;
  mode: CategoryAdoptionMode;
  syncStrategy: CategorySyncStrategy;
  customCodePrefix?: string;
  autoResolveConflict?: boolean;
}

export interface AdoptCategoryRequest {
  sourceCategoryId: string;
  storeId: string;
  localParentId?: string | null;
  adoptionMode: CategoryAdoptionMode;
  syncSubscription: boolean;
}

export interface StoreCategoryBinding {
  bindingId: string;
  sourceCategoryId: string;
  merchantId?: string;
  storeId: string;
  localParentId?: string | null;
  localName: string;
  localDescription?: string | null;
  status: string;
  sourceVersion: number;
  localVersion: number;
  lastSyncedVersion: number;
  adoptionMode: CategoryAdoptionMode | string;
  syncSubscription: boolean;
  sortOrder?: number;
  adoptedAt?: string;
}

export interface CategoryAdoptionPreviewDto {
  sourceCategoryId: string | number;
  sourceCategoryName: string;
  sourceScope: string;
  mode: CategoryAdoptionMode;
  syncStrategy: CategorySyncStrategy;
  categoriesToAdopt: {
    id: string | number;
    name: string;
    code: string;
    level: number;
    parentId?: string | number | null;
    isPrimary?: boolean;
    conflictDetected?: boolean;
    suggestedResolution?: string;
  }[];
  totalCount: number;
  conflictCount: number;
}
