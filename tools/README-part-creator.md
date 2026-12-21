# Part Creator

Tool tạo PNG part cho nhân vật, pet, NPC, boss hoặc effect.

## Cài đặt

Yêu cầu Python 3.10+ và Pillow:

```powershell
python -m pip install pillow
```

## 1. Cắt sprite sheet theo lưới

Mỗi ô trong sheet được xuất thành một part riêng, kèm `manifest.json` và ảnh preview.

```powershell
python tools/part_creator.py sheet `
  --input .\input\pet_sheet.png `
  --out .\out\pet `
  --name pet `
  --cell-width 64 `
  --cell-height 64 `
  --cols 8 `
  --rows 4 `
  --start-id 2000 `
  --scale 2 `
  --trim `
  --padding 1
```

Nếu bỏ `--cols` hoặc `--rows`, tool tự lấy số ô đầy đủ từ kích thước ảnh.

## 2. Tách ảnh đơn thành head/body/leg/pet

Tạo JSON vùng cắt theo tọa độ pixel. Có file mẫu tại `tools/part_regions.example.json`:

```json
{
  "regions": {
    "head": [0, 0, 32, 32],
    "body": [32, 0, 32, 48],
    "leg": [64, 0, 32, 48]
  }
}
```

Chạy:

```powershell
python tools/part_creator.py single `
  --input .\input\character.png `
  --regions .\tools\part_regions.example.json `
  --out .\out\character `
  --name goku `
  --start-id 3000 `
  --scale 2 `
  --trim `
  --padding 1
```

Tên vùng được hỗ trợ: `head`, `body`, `leg`, `pet`, `npc`, `boss`, `effect`.

## Kết quả

Ví dụ output:

```text
out/character/
├── 3000_goku_head.png
├── 3001_goku_body.png
├── 3002_goku_leg.png
├── manifest.json
└── preview.png
```

`manifest.json` lưu ID, tên, kích thước, frame hoặc vùng cắt để dùng cho bước import vào client/server.

## Lưu ý

Tool hiện xuất PNG RGBA và không tự đoán chính xác vùng body từ ảnh bất kỳ. Với ảnh đơn, nên chỉnh vùng trong JSON để tránh cắt nhầm hoặc mất phần trong suốt. Chế độ sprite sheet phù hợp cho animation nhiều frame; chế độ single phù hợp để tạo bộ part từ một ảnh tổng hợp.

## 3. Đọc mẫu part và tỉ lệ trực tiếp từ MySQL

Tool đọc các bảng:

- `part`: lấy `id`, `TYPE`, `DATA`; `DATA` có dạng frame `[imageId, offsetX, offsetY]`.
- `item_template`: lấy mapping `part/head/body/leg` của item.
- `npc_template`: lấy mapping `head/body/leg/avatar` của NPC.
- `player`: lấy một số mẫu ngoại hình hiện có.
- Thư mục `data/`: thống kê kích thước và tỉ lệ PNG, bỏ riêng các ảnh placeholder `1x1`.

Cài driver Python:

```powershell
python -m pip install pymysql
```

Chạy report theo `Config.properties`:

```powershell
python tools/part_creator.py db-report `
  --config .\Config.properties `
  --asset-root .\data `
  --limit 50 `
  --out .\tools\part_db_report.json
```

Có thể override host/user/database bằng `--host`, `--port`, `--user`, `--database`. Mật khẩu vẫn được lấy từ `Config.properties` và không ghi vào report.

Report sẽ chứa mẫu DB và các nhóm kích thước/tỉ lệ phổ biến để chọn kích thước cell, scale và vùng crop khi tạo part.

## 4. Tạo part mới theo part mẫu trong DB

Đây là chế độ dùng khi bạn đã có các image ID mới và muốn tạo bộ cải trang theo đúng kích thước/layout của một bộ đang mặc được.

Ví dụ dùng bộ mẫu mặc định:

```powershell
python tools/part_creator.py template-part `
  --config .\Config.properties `
  --template-head 0 `
  --template-body 1 `
  --template-leg 2 `
  --new-head 3000 `
  --new-body 3001 `
  --new-leg 3002 `
  --head-images 17,18,20 `
  --body-images 80,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16 `
  --leg-images 21,22,23,24,25,26,27,28,29,30,31,32,33,34 `
  --array-head-id 0 `
  --array-head-frames 965,978 `
  --out .\tools\generated_part.json
```

Tool sẽ:

1. Đọc `DATA` của part mẫu từ DB.
2. Giữ nguyên số frame và offset X/Y.
3. Thay image ID bằng danh sách mới.
4. Xuất JSON và file SQL.
5. Nếu thêm `--write-db`, tool sẽ ghi vào bảng `part` và `array_head_2_frames`.

Nếu part mẫu body có 17 frame thì `--body-images` cũng phải có đúng 17 ID. Nếu head có 3 frame thì cần đúng 3 ID. Tool cố tình báo lỗi khi số lượng không khớp để tránh part lệch animation.

Lưu ý: image ID phải là ID ảnh part hợp lệ. `icon_id` của `item_template` không tự động trở thành image ID của part. Bước tạo/copy ảnh mới vào hệ thống asset cần hoàn thành trước, sau đó dùng các ID đó trong `--head-images`, `--body-images`, `--leg-images`.
