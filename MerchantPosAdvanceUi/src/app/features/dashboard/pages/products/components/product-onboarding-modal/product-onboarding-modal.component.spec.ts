import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ProductOnboardingModalComponent } from './product-onboarding-modal.component';

describe('ProductOnboardingModalComponent', () => {
  let component: ProductOnboardingModalComponent;
  let fixture: ComponentFixture<ProductOnboardingModalComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProductOnboardingModalComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(ProductOnboardingModalComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should emit skip when onSkip is called', () => {
    const emitSpy = vi.spyOn(component.skip, 'emit');
    component.onSkip();
    expect(emitSpy).toHaveBeenCalled();
  });

  it('should emit useTemplate when onUseTemplate is called', () => {
    const emitSpy = vi.spyOn(component.useTemplate, 'emit');
    component.onUseTemplate();
    expect(emitSpy).toHaveBeenCalled();
  });

  it('should emit createManual when onCreateManual is called', () => {
    const emitSpy = vi.spyOn(component.createManual, 'emit');
    component.onCreateManual();
    expect(emitSpy).toHaveBeenCalled();
  });
});
