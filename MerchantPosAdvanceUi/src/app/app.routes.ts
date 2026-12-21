import { Routes } from '@angular/router';
import { MainLanding } from './features/landing_page/pages/main.component';
import { MainLayout } from './layouts/main_layout/pages/main-layout.component';
import { OverView } from './features/dashboard/pages/overview/overview.page';
import { DashBoardayout } from './layouts/dashboard_layout/pages/dashboard_layout.component';
import { Transactions } from './features/dashboard/pages/transactions/main.component';
import { Forbidden } from './features/forbidden/pages/main.component';
import { ServerErrorComponent } from './features/server_error/pages/server-error.component';
import { authGuard, permissionGuard, wizardGuard } from './core/guards/auth.guard';
import { InventoryListPage } from './features/dashboard/pages/products/pages/inventory-list/inventory-list.page';
import { OrdersListPage } from './features/dashboard/pages/orders/pages/orders-list/orders-list.page';
import { OrderCreatePage } from './features/dashboard/pages/orders/pages/orders-create/order-create.page';
import { OrderCancelPage } from './features/dashboard/pages/orders/pages/order-cancel/order-cancel.page';
import { ImportReportsPage } from './features/dashboard/pages/products/pages/import-reports/import-reports.page';
import { PayOsConfigPage } from './features/dashboard/pages/settlements/pages/payos-config/payos-config.page';
import { BankPosPage } from './features/dashboard/pages/settlements/pages/bank-pos/bank-pos.page';
import { MerchantSettingsPage } from './features/dashboard/pages/merchant_settings/merchant-settings.page';
import { MoneyOverviewPage } from './features/dashboard/pages/settlements/pages/overview/money-overview.page';
import { TransactionHistoryPage } from './features/dashboard/pages/settlements/pages/ledger-history/transaction-history.page';
import { SetupWizardPage } from './features/setup_wizard/setup-wizard.page';
import { StoreListPage } from './features/dashboard/pages/stores/pages/store-list/store-list.page';

export const routes: Routes = [
  {
    path: 'workspace-start',
    loadComponent: () => import('./features/workspace-start/workspace-start.page').then(m => m.WorkspaceStartPage),
  },
  {
    // DEC-QA-UI-09: route legacy chỉ giữ tương thích, không duy trì UI trùng lặp.
    path: 'store-workspaces',
    redirectTo: 'dashboard/workspace',
    pathMatch: 'full',
  },
  {
    path: 'store-invitation/:id',
    data: { nativeStore: true },
    loadComponent: () =>
      import('./features/staff-invitation/staff-invitation-accept.page').then(
        (m) => m.StaffInvitationAcceptPage,
      ),
  },
  {
    path: 'staff-invitation/:id',
    loadComponent: () =>
      import('./features/staff-invitation/staff-invitation-accept.page').then(
        (m) => m.StaffInvitationAcceptPage,
      ),
  },
  {
    path: '',
    component: MainLayout,
    children: [
      {
        path: '',
        component: MainLanding,
      },
    ],
  },

  {
    path: 'setup-wizard',
    component: SetupWizardPage,
    canActivate: [wizardGuard],
  },

  {
    path: 'verify-email',
    loadComponent: () => import('./features/verify-email/verify-email.page').then(m => m.VerifyEmailPage),
  },

  {
    path: 'forbidden',
    component: Forbidden,
  },

  {
    path: 'server-error',
    component: ServerErrorComponent,
  },

  {
    path: 'dashboard',
    component: DashBoardayout,
    canActivate: [authGuard],
    canActivateChild: [permissionGuard],
    data: {
    },
    children: [
      {
        path: '',
        loadComponent: () =>
          import('./core/authorization/workspace-landing.component').then(
            (m) => m.WorkspaceLandingComponent,
          ),
        pathMatch: 'full',
      },
      {
        path: 'workspace',
        loadComponent: () =>
          import('./features/dashboard/pages/workspace-home/workspace-home.page').then(
            (m) => m.WorkspaceHomePage,
          ),
      },
      {
        path: 'group/capabilities',
        loadComponent: () =>
          import('./features/dashboard/pages/group-config/group-capability-config.page').then(
            (m) => m.GroupCapabilityConfigPage,
          ),
      },
      {
        path: 'business',
        loadComponent: () =>
          import('./features/dashboard/pages/business/business.page').then((m) => m.BusinessPage),
      },
      {
        path: 'overview',
        component: OverView,
      },
      {
        path: 'ai-assistant',
        loadComponent: () =>
          import('./features/dashboard/pages/ai-assistant/ai-assistant.page').then(
            (m) => m.AiAssistantPage,
          ),
      },
      {
        path: 'work-queue',
        loadComponent: () =>
          import('./features/dashboard/pages/work-queue/work-queue.page').then(
            (m) => m.WorkQueuePage,
          ),
      },
      {
        path: 'targets',
        loadComponent: () =>
          import('./features/dashboard/pages/targets/targets.page').then((m) => m.TargetsPage),
      },

      {
        path: 'products',
        children: [
          {
            path: '',
            redirectTo: 'list',
            pathMatch: 'full',
          },
          {
            // Danh sách sản phẩm Đợt 3B Commit 4: ba ngữ cảnh
            // Hệ Thống/Chuỗi/Điểm Kinh Doanh, guard quyền theo
            // policy điều hướng khớp PRODUCT_READ/MANAGE Backend.
            path: 'list',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/merchant-products/merchant-products.routes').then(
                (m) => m.merchantProductListRoutes,
              ),
          },
          {
            path: 'inventory',
            component: InventoryListPage,
          },
          {
            path: 'categories',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/category-list/category-list.routes').then(
                (m) => m.categoryListRoutes,
              ),
          },
          {
            // Danh mục mẫu hệ thống là trang sidebar riêng, tách khỏi
            // danh mục của doanh nghiệp; cùng component khóa nguồn
            // SYSTEM bằng route data, giữ tùy chỉnh bản sao tại chỗ.
            path: 'category-templates',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/category-list/category-list.routes').then(
                (m) => m.systemCategoryTemplateRoutes,
              ),
          },
          {
            // Đơn vị tính hai lớp (Đợt 3A): tab đơn vị doanh nghiệp +
            // đơn vị hệ thống; guard quyền theo policy điều hướng
            // uom-list khớp mã quyền đọc Backend /units/manage.
            path: 'units',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/uom-list/uom-list.routes').then(
                (m) => m.uomListRoutes,
              ),
          },
          {
            // Thư viện Sản phẩm mẫu, nhận mẫu một bước qua
            // POST /api/v1/products/adopt (không còn endpoint mẫu cũ).
            path: 'templates',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/merchant-products/merchant-products.routes').then(
                (m) => m.merchantProductTemplateRoutes,
              ),
          },
          {
            // Bảng giá đa đơn vị Đợt 4 Commit 3: ba ngữ cảnh
            // Hệ Thống/Chuỗi/Điểm Kinh Doanh, guard quyền theo
            // policy điều hướng khớp PRICING_READ/MANAGE Backend.
            path: 'pricing',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/pricing-hub/pricing-hub.routes').then(
                (m) => m.pricingHubRoutes,
              ),
          },
          {
            // Chương trình khuyến mãi đa đơn vị Đợt 5 Commit 3: ba
            // ngữ cảnh Hệ Thống/Chuỗi/Điểm Kinh Doanh, guard quyền
            // theo policy điều hướng khớp PROMOTION_MANAGE/READ/
            // CATALOG Backend 2b.
            path: 'promotions',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/promotion-list/promotion-list.routes').then(
                (m) => m.promotionListRoutes,
              ),
          },
          {
            path: 'import-reports',
            component: ImportReportsPage,
          },
          {
            path: 'receipt',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-receipt/stock-receipt.page').then(
                (m) => m.StockReceiptPage,
              ),
          },
          {
            path: 'issue',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-issue/stock-issue.page').then(
                (m) => m.StockIssuePage,
              ),
          },
          {
            path: 'stocktake',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-take/stock-take.page').then(
                (m) => m.StockTakePage,
              ),
          },
          {
            path: 'lots',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-lots/stock-lots.page').then(
                (m) => m.StockLotsPage,
              ),
          },
          {
            // Cài đặt tại Điểm Kinh Doanh bốn trường; Điểm chỉ sửa
            // của chính mình bằng STORE_PRODUCT_OVERRIDE.
            path: 'store-selling',
            loadChildren: () =>
              import('./features/dashboard/pages/products/pages/merchant-products/merchant-products.routes').then(
                (m) => m.merchantStoreSellingRoutes,
              ),
          },
          {
            path: 'daily-close',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-daily-close/stock-daily-close.page').then(
                (m) => m.StockDailyClosePage,
              ),
          },
          {
            path: 'transfer',
            loadComponent: () =>
              import('./features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page').then(
                (m) => m.StockTransferPage,
              ),
          },
        ],
      },

      {
        // 6B-1a: màn bán hàng mới song song, tải lười; màn cũ
        // orders/create giữ nguyên tới khi tráo menu sau 6B-1c.
        path: 'pos',
        loadComponent: () =>
          import('./features/dashboard/pages/pos/pos.page').then((m) => m.PosPage),
      },
      {
        path: 'orders',
        children: [
          {
            path: '',
            redirectTo: 'list',
            pathMatch: 'full',
          },
          {
            path: 'list',
            component: OrdersListPage,
          },

          {
            path: 'detail/:id',
            loadComponent: () =>
              import('./features/dashboard/pages/orders/pages/order-detail/order-detail.page').then(
                (m) => m.OrderDetailPage,
              ),
          },
          {
            path: 'cancel',
            component: OrderCancelPage,
          },
          {
            path: 'returns',
            loadComponent: () =>
              import('./features/dashboard/pages/orders/pages/sales-return-management/sales-return-management.page').then(
                (m) => m.SalesReturnManagementPage,
              ),
          },
          {
            path: 'create',
            component: OrderCreatePage,
          },
        ],
      },

      {
        path: 'transactions',
        component: Transactions,
      },
      {
        path: 'settlements',
        children: [
          {
            path: 'draft-tax-data',
            loadComponent: () =>
              import('./features/dashboard/pages/settlements/pages/draft-tax-data/draft-tax-data.page').then(
                (m) => m.DraftTaxDataPage,
              ),
          },
          {
            path: 'reconciliation',
            loadComponent: () =>
              import('./features/dashboard/pages/settlements/pages/reconciliation/reconciliation.page').then(
                (m) => m.ReconciliationPage,
              ),
          },
          {
            path: 'cash-shifts',
            loadComponent: () =>
              import('./features/dashboard/pages/settlements/pages/cash-shifts/cash-shifts.page').then(
                (m) => m.CashShiftsPage,
              ),
          },
          {
            path: 'overview',
            component: MoneyOverviewPage,
          },
          {
            path: 'money-accounts',
            loadComponent: () =>
              import('./features/dashboard/pages/settlements/pages/money-accounts/money-accounts.page').then(
                (m) => m.MoneyAccountsPage,
              ),
          },
          {
            path: 'customer-debt',
            loadComponent: () =>
              import('./features/dashboard/pages/settlements/pages/customer-debt/customer-debt.page').then(
                (m) => m.CustomerDebtPage,
              ),
          },
          {
            path: 'config',
            component: PayOsConfigPage,
          },
          {
            path: 'bank-pos',
            component: BankPosPage,
          },

          {
            path: 'ledger',
            children: [
              {
                path: '',
                redirectTo: 'history',
                pathMatch: 'full',
              },
              {
                path: 'history',
                component: TransactionHistoryPage,
              },
            ],
          },
        ],
      },
      {
        path: 'merchant_settings',
        component: MerchantSettingsPage,
      },
      {
        path: 'accounting/journal',
        loadComponent: () =>
          import('./features/dashboard/pages/accounting/pages/journal/journal.page').then(
            (m) => m.JournalPage,
          ),
      },
      {
        path: 'accounting/posting-obligations',
        loadComponent: () =>
          import(
            './features/dashboard/pages/accounting/pages/posting-obligations/posting-obligations.page'
          ).then((m) => m.PostingObligationsPage),
      },
      {
        path: 'accounting/posting-mappings',
        loadComponent: () =>
          import(
            './features/dashboard/pages/accounting/pages/posting-mappings/posting-mappings.page'
          ).then((m) => m.PostingMappingsPage),
      },
      {
        path: 'accounting/tax-aggregation',
        loadComponent: () =>
          import('./features/dashboard/pages/accounting/pages/tax-aggregation/tax-aggregation.page').then(
            (m) => m.TaxAggregationPage,
          ),
      },
      {
        path: 'tax-profiles',
        loadComponent: () =>
          import('./features/dashboard/pages/stores/pages/tax-profiles/tax-profiles.page').then(
            (m) => m.TaxProfilesPage,
          ),
      },
      {
        path: 'excel-templates',
        loadComponent: () =>
          import('./features/dashboard/pages/stores/pages/excel-templates/excel-templates.page').then(
            (m) => m.ExcelTemplatesPage,
          ),
      },
      {
        path: 'store-forms',
        loadComponent: () =>
          import('./features/dashboard/pages/stores/pages/excel-templates/excel-templates.page').then(
            (m) => m.ExcelTemplatesPage,
          ),
      },
      {
        path: 'chain-management',
        loadComponent: () =>
          import('./features/dashboard/pages/chain-management/chain-management.page').then(m => m.ChainManagementPage),
      },
      {
        path: 'stores',
        children: [
          {
            path: '',
            redirectTo: 'list',
            pathMatch: 'full',
          },
          {
            path: 'list',
            component: StoreListPage,
          },
        ],
      },
      {
        path: 'staff',
        children: [
          {
            path: '',
            redirectTo: 'directory',
            pathMatch: 'full',
          },
          {
            // Danh bạ kỳ làm việc + mời theo WorkingContext (commit 4/6).
            path: 'directory',
            loadChildren: () =>
              import(
                './features/dashboard/pages/staff/pages/working-directory/working-directory.routes'
              ).then((m) => m.workingDirectoryRoutes),
          },
          {
            // Đơn gia hạn quản lý theo WorkingContext: trang riêng trên
            // sidebar, tách khỏi danh bạ nhân viên.
            path: 'renewals',
            loadChildren: () =>
              import(
                './features/dashboard/pages/staff/pages/working-directory/working-directory.routes'
              ).then((m) => m.workingRenewalManagementRoutes),
          },
          {
            // Hộp thư gia hạn tự phục vụ của member (commit 5/6): policy
            // menu chỉ yêu cầu WorkingContext, không quyền danh bạ.
            path: 'my-renewals',
            loadChildren: () =>
              import(
                './features/dashboard/pages/staff/pages/working-renewal/working-renewal.routes'
              ).then((m) => m.workingRenewalRoutes),
          },
          {
            path: 'roles',
            loadChildren: () =>
              import(
                './features/dashboard/pages/staff/pages/role-management/role-management.routes'
              ).then((m) => m.roleManagementRoutes),
          },
          {
            // Lời mời đã gửi theo WorkingContext: trang riêng trên
            // sidebar (danh sách + gửi lại/thu hồi + mời thành viên),
            // không còn nút/panel trong danh bạ. Accept route riêng
            // /staff-invitation/:id và /store-invitation/:id không đổi.
            path: 'invitations',
            loadChildren: () =>
              import(
                './features/dashboard/pages/staff/pages/working-directory/working-directory.routes'
              ).then((m) => m.sentInvitationRoutes),
          },
        ],
      },
      {
        path: 'policies',
        children: [
          {
            path: '',
            redirectTo: 'list',
            pathMatch: 'full',
          },
          {
            path: 'list',
            loadComponent: () =>
              import('./features/dashboard/pages/policies/pages/policy-list/policy-list.page').then(
                (m) => m.PolicyListPage,
              ),
          },
          {
            path: ':id',
            loadComponent: () =>
              import('./features/dashboard/pages/policies/pages/policy-detail/policy-detail.page').then(
                (m) => m.PolicyDetailPage,
              ),
          },
        ],
      },
    ],
  },
  {
    // Route không tồn tại: quay về trang đích mặc định thay vì màn hình trắng.
    // TODO: thay bằng trang 404 riêng khi Design System có NotFoundPage.
    path: '**',
    redirectTo: '',
  },
];
