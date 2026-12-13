import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {ChangeDetectionStrategy,Component,DestroyRef,effect,inject,signal,untracked,computed} from '@angular/core';
import {CommonModule,registerLocaleData} from '@angular/common';
import localeVi from '@angular/common/locales/vi';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {TableModule,TableLazyLoadEvent} from 'primeng/table';
import {Subscription,finalize} from 'rxjs';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {AuthorizationFacade} from '../../../../../../core/authorization/authorization.facade';
import {DraftTaxDataService} from '../../../../../../core/services/finance/draft-tax-data.service';
import {DraftTaxRow,DraftTaxQuery} from '../../../../../../shared/interfaces/draft-tax-data.interface';
registerLocaleData(localeVi);
@Component({standalone:true,imports:[CommonModule,FormsModule,RouterLink,TableModule],templateUrl:'./draft-tax-data.page.html',changeDetection:ChangeDetectionStrategy.OnPush})
export class DraftTaxDataPage {
  readonly auth=inject(AuthorizationFacade);private readonly api=inject(DraftTaxDataService);private readonly destroyRef=inject(DestroyRef);
  readonly allowed=computed(()=>this.auth.ready()&&this.auth.can(PERMISSIONS.ACCOUNTING.TAX_REPORT)&&this.auth.can(PERMISSIONS.ACCOUNTING.TAX_PROFILE_VIEW)&&this.auth.can(PERMISSIONS.ORDER.DIRECTORY)&&(this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY)||this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY)));
  readonly rows=signal<DraftTaxRow[]>([]);readonly total=signal(0);readonly selected=signal<DraftTaxRow|null>(null);readonly loading=signal(false);readonly exporting=signal(false);readonly error=signal<string|null>(null);readonly notice=signal<string|null>(null);
  readonly incomplete=computed(()=>this.rows().filter(r=>r.missingEvidence.length>0).length);
  from='';to='';page=0;size=10;private readRequest?:Subscription;private exportRequest?:Subscription;
  constructor(){effect(()=>{this.allowed();this.auth.context.currentStoreId();untracked(()=>{this.readRequest?.unsubscribe();this.exportRequest?.unsubscribe();this.rows.set([]);this.total.set(0);this.selected.set(null);this.error.set(null);this.notice.set(null);this.loading.set(false);this.exporting.set(false);});});}
  private query():DraftTaxQuery|null{const store=this.auth.context.currentStoreId();if(!this.allowed()||!store)return null;if(!this.from||!this.to||this.from>=this.to){this.error.set('Chọn Store và khoảng thời gian Order [từ, đến) hợp lệ; đây chưa phải kỳ khai thuế.');return null;}return {storeId:store,from:this.from,to:this.to,page:this.page,size:this.size};}
  filter(){this.page=0;this.load();}
  lazy(e:TableLazyLoadEvent){this.size=e.rows??10;this.page=Math.floor((e.first??0)/this.size);if(this.from&&this.to)this.load();}
  load(){const q=this.query();if(!q)return;this.readRequest?.unsubscribe();this.error.set(null);this.selected.set(null);this.loading.set(true);this.readRequest=this.api.read(q).pipe(finalize(()=>this.loading.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:p=>{this.rows.set(p.content);this.total.set(p.totalElements);},error:()=>{this.rows.set([]);this.total.set(0);this.error.set('Không tải được bằng chứng nháp. Kiểm tra permission, Store và khoảng ngày; không suy số thuế 0.');}});}
  export(){const q=this.query();if(!q||this.exporting())return;this.exporting.set(true);this.notice.set(null);this.error.set(null);this.exportRequest=this.api.export(q).pipe(finalize(()=>this.exporting.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:f=>{const url=URL.createObjectURL(new Blob(['\ufeff',f.csv],{type:'text/csv;charset=utf-8'}));const a=document.createElement('a');a.href=url;a.download=f.filename;a.click();URL.revokeObjectURL(url);this.notice.set(`Đã nhận CSV DRAFT của trang hiện tại: ${f.exportedRows}/${f.totalRows} Order; không phải tờ khai.`);},error:()=>this.error.set('Không nhận được file nháp từ server. Chưa xác nhận xuất thành công.')});}
}
