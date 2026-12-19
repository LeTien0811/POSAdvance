/**
 * Thumbnail helper thuần cho ảnh sản phẩm (Media Đợt 2 Commit 2).
 * Chỉ biến đổi URL Cloudinary đúng cấu trúc https + host chính xác
 * res.cloudinary.com + segment image/upload liên tiếp; chèn
 * c_fill,w,h,f_auto,q_auto ngay sau upload, trước version v{digits}.
 * f_auto chỉ dùng lúc hiển thị, không bật khi upload. URL ngoài,
 * URL cũ read-only hoặc không parse được trả nguyên trạng. Không
 * lưu URL thumbnail vào DB/value.
 */
export function productImageThumbnailUrl(
  url: string,
  width = 200,
  height = 200,
): string {
  let parsed: URL;
  try {
    parsed = new URL(url);
  } catch {
    return url;
  }
  if (parsed.protocol !== 'https:' || parsed.hostname !== 'res.cloudinary.com') {
    return url;
  }
  const segments = parsed.pathname.split('/').filter((segment) => segment.length > 0);
  // Cấu trúc: {cloudName}/image/upload/...
  const uploadIndex = segments.findIndex(
    (segment, index) => segment === 'upload' && segments[index - 1] === 'image',
  );
  if (uploadIndex < 1 || uploadIndex + 1 >= segments.length) {
    return url;
  }
  const next = segments[uploadIndex + 1];
  // Đã có transformation ngay sau upload: giữ nguyên, không chèn đúp.
  if (/^[a-z]{1,3}_[^/]+(,[a-z]{1,3}_[^/]+)*$/.test(next) && !/^v\d+$/.test(next)) {
    return url;
  }
  const transformation = `c_fill,w_${width},h_${height},f_auto,q_auto`;
  segments.splice(uploadIndex + 1, 0, transformation);
  parsed.pathname = '/' + segments.join('/');
  return parsed.toString();
}
