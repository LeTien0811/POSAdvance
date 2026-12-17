import { TestBed } from '@angular/core/testing';
import { Subject, of } from 'rxjs';
import { CategoryService } from './category.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
describe('Scoped Category dropdown data', () => {
  let service: CategoryService;
  let api: {get: ReturnType<typeof vi.fn>};
  beforeEach(() => {
    api = {get: vi.fn()};
    TestBed.configureTestingModule({providers: [{provide: ApiService, useValue: api}, {provide: NGXLogger, useValue: {debug: vi.fn(), error: vi.fn()}}]});
    service = TestBed.inject(CategoryService);
  });
  it('uses flat Category endpoint and discards a late response after switching Store context', () => {
    const old = new Subject<any>(); api.get.mockReturnValue(old);
    service.fetchCategories({view: 'STORE', storeId: 'a'});
    api.get.mockReturnValue(of({data: {content: [{id: 'cat-b', name: 'B', scope: 'MERCHANT'}], totalElements: 1}}));
    service.fetchCategories({view: 'STORE', storeId: 'b'});
    old.next({data: {content: [{id: 'cat-a', name: 'A'}], totalElements: 1}}); old.complete();
    expect(service.categories().map(c => c.id)).toEqual(['cat-b']);
    expect(api.get).toHaveBeenLastCalledWith('/api/v1/categories', {page: 0, size: 100, sort: 'sortOrder,asc'});
    expect(api.get.mock.calls[1][1]).not.toHaveProperty('storeId');
  });
  it('clears cached options without making an unauthorized supplementary request', () => {
    service.clear(); expect(service.categories()).toEqual([]); expect(api.get).not.toHaveBeenCalled();
  });
});
