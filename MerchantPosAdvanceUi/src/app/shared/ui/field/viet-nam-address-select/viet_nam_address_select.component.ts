import { Component, EventEmitter, Input, OnInit, Output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SelectModule } from 'primeng/select';
import { FloatLabelModule } from 'primeng/floatlabel';
import { getProvinces, getDistricts, getWards, Province, District, Ward } from 'vietnam-provinces';
import { Textarea } from 'primeng/textarea';

@Component({
  selector: 'app-viet-nam-address-select',
  standalone: true,
  imports: [FormsModule, SelectModule, FloatLabelModule, Textarea],
  templateUrl: 'viet_nam_address_select.component.html',
})
export class VietNamAddressSelectComponent implements OnInit {
  @Output() fullAddress = new EventEmitter<string>();
  @Input() labelInput: string = 'Địa chỉ chi tiết';
  @Input() dataFirts: string = '';
  provinces: Province[] = [];
  districts: District[] = [];
  wards: Ward[] = [];

  selectedProvince: Province | null = null;
  selectedDistrict: District | null = null;
  selectedWard: Ward | null = null;
  detailAdress: string = '';

  blockDistrict = signal<boolean>(true);
  blockWard = signal<boolean>(true);

  ngOnInit(): void {
    try {
      this.provinces = getProvinces();
      if (this.dataFirts) {
        const addressParts = this.dataFirts.split(',');
        if (addressParts.length >= 4) {
          let indexProvince = addressParts.length - 1;
          let indexDistrict = addressParts.length - 2;
          let indexWard = addressParts.length - 3;
          let indexDetailAdress = addressParts.length - 4;

          if (indexDetailAdress < 0) {
            this.detailAdress = addressParts[0].trim();
          } else {
            for (let i = 0; i <= indexDetailAdress; i++) {
              this.detailAdress += addressParts[i].trim();
              if (i < indexDetailAdress) {
                this.detailAdress += ', ';
              }
            }
          }

          this.selectedProvince =
            this.provinces.find(
              (province) => province.name === addressParts[indexProvince].trim(),
            ) || null;
          this.onProvinceChange();

          this.selectedDistrict =
            this.districts.find(
              (district) => district.name === addressParts[indexDistrict].trim(),
            ) || null;
          this.onDistrictChange();

          this.selectedWard =
            this.wards.find((ward) => ward.name === addressParts[indexWard].trim()) || null;
        }
      }
    } catch (error) {
      console.error('Lỗi lấy danh sách tỉnh thành:', error);
    }
  }

  onProvinceChange(): void {
    this.selectedDistrict = null;
    this.selectedWard = null;
    this.wards = [];

    if (this.selectedProvince) {
      this.districts = getDistricts(this.selectedProvince.code);
      this.blockDistrict.set(false);
    } else {
      this.districts = [];
    }
  }

  onDistrictChange(): void {
    this.selectedWard = null;

    if (this.selectedDistrict) {
      this.wards = getWards(this.selectedDistrict.code);
      this.blockWard.set(false);
    } else {
      this.wards = [];
    }
  }

  checkField(): void {
    try {
      if (
        this.selectedProvince &&
        this.selectedDistrict &&
        this.selectedWard &&
        this.detailAdress
      ) {
        const fullAddr = `${this.detailAdress.trim()}, ${this.selectedWard.name}, ${this.selectedDistrict.name}, ${this.selectedProvince.name}`;

        this.fullAddress.emit(fullAddr);
        console.log(fullAddr);
      }
    } catch (error) {
      console.error('Lỗi khi gọp địa chỉ:', error);
    }
  }
}
