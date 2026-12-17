import { ProductDeleteModalComponent } from './product-delete-modal.component';
describe('ProductDeactivateConfirmation', () => {
  it('clears confirmation when the selected target changes', () => {
    const modal = new ProductDeleteModalComponent();
    modal.expectedName = 'A';
    modal.confirmText.set('A');
    expect(modal.isMatch()).toBe(true);
    modal.expectedName = 'B';
    expect(modal.confirmText()).toBe('');
    expect(modal.isMatch()).toBe(false);
  });
  it('never confirms a blank name or while a request is running', () => {
    const modal = new ProductDeleteModalComponent();
    const emitted = vi.fn();
    modal.confirm.subscribe(emitted);
    modal.expectedName = ' ';
    modal.confirmText.set(' ');
    modal.onConfirm();
    modal.expectedName = 'A';
    modal.confirmText.set('A');
    modal.isLoading = true;
    modal.onConfirm();
    expect(emitted).not.toHaveBeenCalled();
  });
});
