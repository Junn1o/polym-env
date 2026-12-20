# Villager Helper

Giúp giao dịch, breed và quản lý dân làng. Chạy được cả khi server không cài polym-env (chế độ chỉ client), và lấy dữ liệu chính xác từ server khi server có polym-env (chơi đơn luôn có).

Mở menu: `/vh menu`. Mặc định không gán phím nào; ai cần thì gán trong Options → Controls → Villager Helper. Gõ `/vh` để xem toàn bộ lệnh.

## Chỉ cần client
- Bảng phân tích giá khi trade (giá gốc → giá thật, cầu, uy tín, Hero of the Village, khóa trade, restock).
- Lưu trade theo server/world, HUD khi nhìn dân làng, `/vh find`.
- HUD mặc định chỉ hiện khi **nhìn vào dân làng và giữ Shift**. Tắt chế độ này trong `/vh menu` → Cài đặt, hoặc gõ `/vh shift`.
- Wishlist reroll thủ thư, theo dõi chữa zombie, quét làng (`/vh scan`), nhớ giường khi thấy dân làng ngủ.
- Mô phỏng đường dân làng tới giường (`/vh path`) bằng bộ tìm đường của game.
- Tự trồng lại sau khi gặt (`/vh replant`, mặc định tắt).

## Khi server có polym-env
- Thức ăn và túi đồ thật của từng dân làng, sẵn sàng breed hay thiếu bao nhiêu điểm, thời gian hồi breed, trẻ con còn bao lâu lớn.
- Giường và workstation dân làng đã nhận (đánh dấu bằng hạt trong thế giới), có đi tới được không.
- Giường trống/đã có chủ và workstation trống quanh bạn (tab Quét làng), số lần restock hôm nay, uy tín thật tách theo loại gossip.
- Thời gian chữa zombie chính xác.

Phần server chỉ đọc dữ liệu, không thay đổi dân làng. Người chơi chỉ hỏi được về thực thể trong vòng 64 block và chỉ thấy uy tín của chính mình.

## Code
- Server/chung: `src/main/java/com/junnio/villager` (entrypoint `VillagerHelperEntry`, payload trong `VillagerNet`).
- Client: `src/client/java/com/junnio/villager/client` (entrypoint `VillagerHelperClientEntry`).
- Bản dịch: `src/client/resources/assets/villagerhelper/lang`.
- Chỉ chạy trên 1.21.11 (bọc trong `//? if >=1.21.11`); các bản cũ hơn vẫn build được và tính năng này tắt.
