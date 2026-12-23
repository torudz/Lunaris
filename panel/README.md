# NRO Panel

Panel PHP cho rate server, bảo trì từ xa, lịch Đua Top, Top Chi Chi, phần thưởng Top Chi Chi, quản lý account và thông báo game. Server Java đọc rate mới trong khoảng 10 giây, trạng thái bảo trì và lệnh đăng xuất tài khoản bị khóa hoặc vô hiệu hóa trong khoảng 3 giây qua DB. Panel cho sửa một số cột account được liệt kê bên dưới; không sửa dữ liệu `player`.

## Thử trên máy Windows

Máy đã có XAMPP: bật MySQL trong XAMPP, import `sql/panel.sql` vào DB `nro`, copy `private/config.example.php` thành `private/config.php` và điền thông tin kết nối DB. Để thử qua HTTP, đặt `require_https` thành `false`; panel sẽ chỉ cho IP loopback truy cập. Mở PowerShell tại thư mục dự án và chạy:

```powershell
& 'C:\xampp\php\php.exe' -S 127.0.0.1:8088 -t 'panel\public'
```

Sau đó mở `http://127.0.0.1:8088/` và đăng nhập bằng **tài khoản game có `account.is_admin=1`, `active=1`, `ban=0`**. Bản Java mới cần được build/chạy để thay đổi rate trên panel có hiệu lực trong game.

## Triển khai trên VPS

1. Sao lưu DB, rồi import `sql/panel.sql` vào cùng database NRO. File dùng `CREATE TABLE IF NOT EXISTS` và `INSERT IGNORE`; import lại không xóa dữ liệu cũ.
2. Cài PHP 8.1+ với `pdo_mysql`, `mbstring`, HTTPS cho virtual host. Đặt **document root** của web server trỏ đúng vào thư mục `panel/public`, không trỏ vào `panel` hay toàn bộ source game.
3. Copy `panel/private/config.example.php` thành `panel/private/config.php` và điền DB. Panel dùng tài khoản admin trong bảng `account`; không cần tạo mật khẩu panel riêng. Không đưa `config.php` lên git.
4. DB user của panel cần `SELECT` trên `account` (gồm cột `password` để đối chiếu đúng cách đăng nhập game), `player`, `top_race_rewards`, `chi_chi_top`, `chi_chi_top_score`, `chi_chi_top_result`, `chi_chi_top_reward`, `top_race_schedule`, `bank_transfers`, `payments`, `mob_template`, `npc_template`; `SELECT, INSERT, UPDATE, DELETE` trên `notify`, `item_shop_option`; `SELECT, INSERT, UPDATE` trên `shop`, `tab_shop`, `item_shop`, `item_option_template`; `SELECT, UPDATE` trên `item_template`, `map_template`; `UPDATE` trên các cột `account.ban`, `active`, `is_admin`, `vnd`, `tongnap`, `thoi_vang`, `luotquay`, `vang`, `update_time`; `SELECT, UPDATE` trên `server_rate_config`, `server_maintenance`; `SELECT, INSERT, UPDATE, DELETE` trên `panel_login_guard`; `SELECT, INSERT, UPDATE` trên `panel_account_action`; `INSERT` trên `panel_audit_log`; `INSERT, UPDATE` trên `chi_chi_top`, `top_race_schedule`; `INSERT, DELETE` trên `chi_chi_top_reward`. Dùng cùng múi giờ DB với server game để lịch chạy đúng giờ.
5. Anh tự build/deploy server Java như trước. Sau khi chạy bản mới, thử đổi một rate trên panel và xem `server_rate_config` cùng hành vi trong game.

`server.expfixed`, `server.expserver`, `server.allserver`, `server.dropserver`, `server.goldserver` trong `Config.properties` là giá trị dự phòng lúc khởi động. Khi có hàng `server_rate_config.id=1`, giá trị trong DB sẽ được nạp và thay thế chúng. Nếu VPS đang dùng rate khác x3/x1/x1/x1/x1, sửa hàng đó trước khi chạy server mới.

Panel chỉ cho sửa lịch/quà của top chưa bắt đầu; top đã chụp điểm hoặc phát thưởng chỉ xem. Lịch Đua Top cũng chỉ sửa trước khi bắt đầu. Các thao tác ghi đều có CSRF token và ghi vào `panel_audit_log`.

Trang **Quản lý account** tìm theo ID hoặc tên đăng nhập, xem nhân vật và trạng thái, khóa/mở khóa tài khoản thường. Hồ sơ theo ID cho phép cập nhật `active`, `is_admin`, `vnd`, `tongnap`, `thoi_vang`, `luotquay`, `vang`. Mỗi thay đổi cần nhập lý do và mật khẩu admin; nhật ký lưu giá trị trước và sau. Phải khóa tài khoản và chờ lệnh đăng xuất trả về `KICKED` hoặc `OFFLINE` trước khi sửa số dư hoặc tài sản để phiên game đang online không ghi đè DB. Khóa hoặc vô hiệu hóa account gửi lệnh để bản Java mới đăng xuất người đang online. Không thể tự sửa account admin đang đăng nhập, khóa admin, hoặc bỏ quyền admin cuối cùng. Import lại `sql/panel.sql` để tạo bảng `panel_account_action` trước khi dùng chức năng này.

Trang **Nhân vật** cho tìm theo ID, tên nhân vật hoặc account và mở hồ sơ account liên kết. Trang **Giao dịch nạp** tra cứu `bank_transfers` và `payments`; không sửa cờ đã cộng tiền vì luồng thanh toán riêng xử lý cờ này.

Menu trái có vùng cuộn độc lập trên màn hình desktop. Danh sách quản trị mặc định theo ID tăng dần, có nút đổi chiều và phân trang; bảng xếp hạng Top Chi Chi vẫn theo điểm hoặc hạng chốt. Trang **Thông báo** cho thêm, sửa, xóa dữ liệu trong `notify`; bản Java mới đọc DB khi người chơi mở tab thông báo nên thay đổi có hiệu lực ở lần mở kế tiếp. Trang **Danh mục vật phẩm** tra ID và tên vật phẩm để dùng khi đặt quà top. Trang **Điểm & quà top** xem điểm hoặc kết quả đã chốt của Top Chi Chi và quà Đua Top cùng trạng thái nhận.

Trang **Shop & món bán** cho tạo/sửa shop theo NPC, tạo/đổi tên tab, thêm/sửa/ẩn món bán (`item_shop`), thêm/sửa/xóa option của món (`item_shop_option`) và tạo/đổi tên option template. Panel liệt kê món theo ID tăng dần mặc định; trong game, `ShopDAO` sắp món đang bán theo `create_time DESC`, nên thứ tự lúc mở shop có thể khác bảng quản trị. Trang **Item template** cho sửa tên, mô tả, loại, giới tính, cấp, icon, part, sức mạnh yêu cầu, giá, trạng thái cộng dồn và các phần hiển thị. Các thay đổi này được ghi nhật ký và **cần khởi động lại Java** vì `ShopDAO` và `Manager` nạp shop/template vào bộ nhớ khi khởi động. ID tab #41–43 được Java ánh xạ tới dữ liệu món của tab #10–12. Panel giữ nguyên ID vật phẩm và dùng `is_sell=0` để ẩn món thay cho xóa hàng.

Trang **Quản lý map** tìm theo ID/tên, xem số khu, sức chứa, số quái và NPC. Cửa sổ sửa hiển thị từng quái/NPC theo tên từ template, với các ô cấp, HP, X, Y và tham số NPC nếu có; có thể thêm hoặc xóa từng dòng. Panel đọc cả định dạng JSON cũ của `map_template` và lưu thành JSON chuẩn sau khi xác thực; mỗi lần lưu cần mật khẩu admin và được ghi nhật ký. ID map, dữ liệu địa hình và cổng dịch chuyển được giữ nguyên. Java nạp `map_template` lúc khởi động nên cần khởi động lại sau khi sửa.

Các form chọn vật phẩm và option tra cứu theo ID hoặc tên trực tiếp từ `item_template` và `item_option_template`; quà top có bộ thêm nhiều option tự tạo JSON, và có thể mở mục nhập ID thủ công nếu cần. Danh sách shop, item template và quà top hiển thị tên cùng ảnh theo `item_template.icon_id`. Ảnh được đọc từ `data/icon/x2/<icon_id>.png` trong thư mục dự án và chỉ trả về cho admin đã đăng nhập. Khi triển khai panel riêng trên VPS, cần giữ thư mục `data/icon/x2` ở vị trí tương ứng cạnh `panel`, nếu không ảnh sẽ hiển thị ký hiệu thay thế.

Nút **bật bảo trì** chặn đăng nhập và đăng xuất người chơi đang online, nhưng giữ tiến trình Java chạy để có thể tắt bảo trì từ panel. Nút **tắt bảo trì** mở đăng nhập lại. Nếu dùng lệnh bảo trì cũ trong console (`bt`) thì tiến trình Java sẽ đóng; panel không thể bật lại một tiến trình đã dừng. Trạng thái “Chưa kết nối server Java” nghĩa là chưa build/chạy bản Java mới hoặc bản mới chưa gửi heartbeat trong 15 giây.

Bảo trì tự động hằng ngày là tính năng riêng. Mặc định `server.automain=false` trong `Config.properties`; đổi thành `true` nếu muốn tự bảo trì lúc 04:30 theo giờ máy chủ. Có thể dùng lệnh console `bat`/`tat` để bật/tắt trong lúc chạy. Chế độ tự động chỉ chạy một luồng và thông báo mỗi phút trong khoảng đếm ngược 5 phút.

Top Chi Chi mới có điểm riêng theo `top_key`, nhưng hoạt động phát điểm vẫn phải gọi `ChiChiTopService.gI().addScore(topKey, player, amount)` trong code game. Panel chỉ tạo top, lịch và quà; nó không thể tự biết hành động nào của người chơi cần cộng điểm.

## Ví dụ cấu hình Nginx

```nginx
server {
    listen 443 ssl;
    server_name panel.example.com;
    root /var/www/nro-panel/public;
    index index.php;
    location / { try_files $uri $uri/ /index.php?$query_string; }
    location ~ \.php$ {
        include fastcgi_params;
        fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
        fastcgi_pass unix:/run/php/php8.2-fpm.sock;
    }
}
```

Thay domain, đường dẫn và PHP socket theo VPS của anh. Chỉ mở panel qua HTTPS; nên thêm giới hạn IP/VPN ở web server nếu có IP quản trị cố định.
