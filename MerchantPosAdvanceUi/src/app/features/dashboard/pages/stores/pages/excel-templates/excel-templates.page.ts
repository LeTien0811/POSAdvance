import {ChangeDetectionStrategy,Component,DestroyRef,effect,inject,signal,untracked} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {TableModule,TableLazyLoadEvent} from 'primeng/table';
import {Subscription,finalize} from 'rxjs';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {AuthorizationFacade} from '../../../../../../core/authorization/authorization.facade';
import {ExcelTemplateService} from '../../../../../../core/services/merchants/excel-template.service';
import {StoreManagementService,StoreResponse} from '../../../../../../core/services/merchants/store-management.service';
import {EXCEL_TEMPLATE_KINDS,ExcelTemplateKind,ExcelTemplateVersion,ExcelTemplateView,ExcelTemplateDownload} from '../../../../../../shared/interfaces/excel-template.interface';
@Component({standalone:true,imports:[CommonModule,FormsModule,RouterLink,TableModule],templateUrl:'./excel-templates.page.html',changeDetection:ChangeDetectionStrategy.OnPush})
export class ExcelTemplatesPage {
  readonly auth=inject(AuthorizationFacade);private readonly api=inject(ExcelTemplateService);private readonly storesApi=inject(StoreManagementService);private readonly destroyRef=inject(DestroyRef);
  readonly kinds=EXCEL_TEMPLATE_KINDS;readonly rows=signal<ExcelTemplateView[]>([]);readonly total=signal(0);readonly stores=signal<StoreResponse[]>([]);
  readonly selected=signal<ExcelTemplateVersion|null>(null);readonly effective=signal<ExcelTemplateVersion|null>(null);readonly history=signal<Record<string,unknown>[]>([]);
  readonly loading=signal(false);readonly busy=signal(false);readonly error=signal<string|null>(null);readonly notice=signal<string|null>(null);
  kind:ExcelTemplateKind='SHIFT_CLOSE';filterKind:ExcelTemplateKind|''='';storeIds:string[]=[];validFrom='';validTo='';archiveReason='';file:File|null=null;page=0;size=10;
  private subscriptions:Subscription[]=[];private attempt?:{fingerprint:string;key:string};
  constructor(){effect(()=>{this.auth.ready();this.auth.context.currentStoreId();this.auth.isOwner();untracked(()=>{this.subscriptions.forEach(s=>s.unsubscribe());this.rows.set([]);this.stores.set([]);this.storeIds=[];this.file=null;this.attempt=undefined;this.selected.set(null);this.effective.set(null);this.history.set([]);this.busy.set(false);this.error.set(null);this.load();});});}
  load(){if(!this.auth.ready())return;if(this.auth.isOwner()){
    this.loading.set(true);this.subscriptions.push(this.api.list(this.page,this.size,this.filterKind||undefined).pipe(finalize(()=>this.loading.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:p=>{this.rows.set(p.content);this.total.set(p.totalElements);},error:()=>this.error.set('Không tải được mẫu Merchant; cần quyền Owner đã xác minh.')}));
    this.subscriptions.push(this.storesApi.getStores().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:s=>this.stores.set(s),error:()=>this.error.set('Không tải được Store để cấp mẫu.')}));
  }}
  lazy(e:TableLazyLoadEvent){this.size=e.rows??10;this.page=Math.floor((e.first??0)/this.size);this.load();}
  revision(v:ExcelTemplateVersion){this.selected.set(v);this.kind=v.kind;this.storeIds=[...v.storeIds];this.validFrom=v.validFrom;this.validTo=v.validTo??'';this.file=null;this.history.set([]);this.loadHistory(v.id);}
  newFamily(){this.selected.set(null);this.file=null;this.storeIds=[];this.validFrom='';this.validTo='';this.attempt=undefined;}
  choose(event:Event){this.file=null;this.attempt=undefined;const file=(event.target as HTMLInputElement).files?.[0];if(!file)return;if(file.size>262144||!file.name.toLowerCase().endsWith('.xlsx')){this.error.set('Chỉ nhận XLSX tối đa 256KB, một sheet, không công thức/macro/link ngoài.');return;}this.error.set(null);this.file=file;}
  publish(){if(!this.auth.isOwner()||!this.file||this.busy()||!this.storeIds.length||!this.validFrom)return;
    const metadata={kind:this.kind,storeIds:[...this.storeIds],validFrom:this.validFrom,validTo:this.validTo||null,previousVersionId:this.selected()?.id??null};const fingerprint=JSON.stringify(metadata)+this.file.name+this.file.size+this.file.lastModified;
    if(!this.attempt||this.attempt.fingerprint!==fingerprint)this.attempt={fingerprint,key:crypto.randomUUID()};this.busy.set(true);this.error.set(null);this.notice.set(null);
    this.subscriptions.push(this.api.publish(metadata,this.file,this.attempt.key).pipe(finalize(()=>this.busy.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:v=>{this.notice.set(`Server đã tạo revision ${v.revision}; bản cũ được giữ trong lịch sử.`);this.selected.set(v);this.file=null;this.load();},error:()=>this.error.set('Không lưu được mẫu. Kiểm tra quyền, hiệu lực, Store, xung đột phiên bản và file XLSX.')}));
  }
  archive(v:ExcelTemplateVersion){if(!this.auth.isOwner()||this.busy()||!this.archiveReason)return;this.busy.set(true);this.notice.set(null);
    this.subscriptions.push(this.api.archive(v.id,this.archiveReason,crypto.randomUUID()).pipe(finalize(()=>this.busy.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:()=>{this.notice.set('Đã ghi ngừng cấp phát; không xóa phiên bản/file lịch sử.');this.load();this.loadHistory(v.id);},error:()=>this.error.set('Không ngừng cấp phát được mẫu.')}));
  }
  loadHistory(id:string){this.subscriptions.push(this.api.history(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:h=>this.history.set(h),error:()=>this.error.set('Không đọc được lịch sử mẫu.')}));}
  resolve(){const store=this.auth.context.currentStoreId();if(!store||this.busy())return;this.busy.set(true);this.error.set(null);this.effective.set(null);
    this.subscriptions.push(this.api.effective(store,this.kind).pipe(finalize(()=>this.busy.set(false)),takeUntilDestroyed(this.destroyRef)).subscribe({next:v=>this.effective.set(v),error:()=>this.error.set('Không có đúng một mẫu hiệu lực/được cấp hoặc bạn thiếu quyền Store. Không dùng mẫu dự phòng hết hạn.')}));}
  downloadOwner(id:string){this.subscriptions.push(this.api.downloadOwner(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:f=>this.download(f),error:()=>this.error.set('Không tải được phiên bản lịch sử.')}));}
  downloadStore(){const store=this.auth.context.currentStoreId();if(!store)return;this.subscriptions.push(this.api.downloadStore(store,this.kind).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:f=>this.download(f),error:()=>this.error.set('Mẫu không còn hiệu lực/được cấp.')}));}
  private download(f:ExcelTemplateDownload){const bytes=Uint8Array.from(atob(f.base64),c=>c.charCodeAt(0));const url=URL.createObjectURL(new Blob([bytes],{type:f.contentType}));const link=document.createElement('a');link.href=url;link.download=f.filename;link.click();URL.revokeObjectURL(url);this.notice.set('Đã nhận file từ server. Mẫu bố cục chưa phải số liệu kiểm đếm; xuất bản có dữ liệu tại màn hình ca.');}
}
