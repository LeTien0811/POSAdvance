export interface IndustryCategory {
  code: string;
  name: string;
  icon: string;
  description: string;
  taxGroup: 'DISTRIBUTION' | 'SERVICE' | 'FNB' | 'OTHER';
}

export const INDUSTRY_CATEGORIES: IndustryCategory[] = [
  {
    code: 'FNB',
    name: 'Nhà hàng, Quán ăn, Cà phê & Đồ uống',
    icon: 'matRestaurant',
    description: 'Quán cà phê, trà sữa, quán ăn, nhà hàng, tiệm bánh',
    taxGroup: 'FNB',
  },
  {
    code: 'RETAIL_FASHION',
    name: 'Thời trang, Phụ kiện & Mỹ phẩm',
    icon: 'matCheckroom',
    description: 'Quần áo, giày dép, túi xách, trang sức, mỹ phẩm làm đẹp',
    taxGroup: 'DISTRIBUTION',
  },
  {
    code: 'RETAIL_GROCERY',
    name: 'Tạp hóa, Siêu thị mini & Thực phẩm',
    icon: 'matLocalGroceryStore',
    description: 'Hàng tiêu dùng nhanh, nông sản, thực phẩm tươi sống',
    taxGroup: 'DISTRIBUTION',
  },
  {
    code: 'RETAIL_ELECTRONICS',
    name: 'Điện máy, Công nghệ & Phụ kiện',
    icon: 'matDevices',
    description: 'Điện thoại, máy tính bảng, linh kiện và thiết bị thông minh',
    taxGroup: 'DISTRIBUTION',
  },
  {
    code: 'RETAIL_GENERAL',
    name: 'Bán lẻ hàng hóa khác',
    icon: 'matStorefront',
    description: 'Sách, văn phòng phẩm, đồ gia dụng, hoa và quà tặng',
    taxGroup: 'DISTRIBUTION',
  },
  {
    code: 'SERVICE_BEAUTY',
    name: 'Spa, Cắt tóc & Chăm sóc sắc đẹp',
    icon: 'matSpa',
    description: 'Salon tóc, tiệm nail, spa thẩm mỹ, dịch vụ massage',
    taxGroup: 'SERVICE',
  },
  {
    code: 'SERVICE_REPAIR',
    name: 'Sửa chữa & Bảo dưỡng',
    icon: 'matBuild',
    description: 'Sửa chữa điện máy, bảo dưỡng xe máy, ô tô, điện tử gia dụng',
    taxGroup: 'SERVICE',
  },
  {
    code: 'SERVICE_HOSPITALITY',
    name: 'Lưu trú & Du lịch',
    icon: 'matHotel',
    description: 'Khách sạn mini, homestay, nhà nghỉ, dịch vụ lưu trú',
    taxGroup: 'SERVICE',
  },
  {
    code: 'OTHER',
    name: 'Ngành nghề khác',
    icon: 'matMoreHoriz',
    description: 'Các mô hình kinh doanh hoặc dịch vụ đặc thù khác',
    taxGroup: 'OTHER',
  },
];
