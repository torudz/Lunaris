CREATE TABLE IF NOT EXISTS `tori_vip` (
  `vip_level` int(11) NOT NULL,
  `name` varchar(50) NOT NULL,
  `cost` int(11) NOT NULL DEFAULT 0,
  `vip_days` int(11) NOT NULL DEFAULT 30,
  `max_purchase` int(11) NOT NULL DEFAULT 4,
  `give_pet` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 = tang de tu thuong neu chua co pet',
  `start_date` datetime NOT NULL,
  `end_date` datetime NOT NULL,
  `menu_desc` text NOT NULL,
  `items` text NOT NULL COMMENT 'JSON: [{"id":457,"quantity":200,"options":[[50,10],[77,10]]}]',
  `is_active` tinyint(1) NOT NULL DEFAULT 1,
  PRIMARY KEY (`vip_level`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO `tori_vip` (`vip_level`, `name`, `cost`, `vip_days`, `max_purchase`, `give_pet`, `start_date`, `end_date`, `menu_desc`, `items`, `is_active`) VALUES
(1, 'Vip 1', 50000, 30, 4, 1, '2026-06-05 00:00:00', '2026-12-05 23:59:59',
 'Nâng cấp VIP 1 bạn sẽ nhận được\n200 thỏi vàng, 10 phiếu giảm giá 80%\nX3 Kinh nghiệm toàn mùa\nThú cưỡi ve sầu xên hsd 30 ngày\nTặng 1 đệ tử, 5 viên đá bảo vệ\nPet bọ cánh cứng hsd 30 ngày\nBúa hắc hường hsd 30 ngày',
 '[{"id":457,"quantity":200,"options":[]},{"id":459,"quantity":10,"options":[]},{"id":1252,"quantity":1,"options":[[50,10],[77,10],[103,10],[93,30]]},{"id":1248,"quantity":1,"options":[[50,10],[77,10],[103,10],[93,30]]},{"id":1256,"quantity":1,"options":[[50,10],[77,10],[103,10],[93,30]]},{"id":987,"quantity":5,"options":[]}]',
 1),
(2, 'Vip 2', 100000, 30, 4, 1, '2026-06-05 00:00:00', '2026-12-05 23:59:59',
 'Nâng cấp VIP 2 bạn sẽ nhận được\n500 thỏi vàng, 10 phiếu giảm giá 80%\nX3 Kinh nghiệm toàn mùa\nThú cưỡi ve sầu xên hsd 30 ngày\nTặng 1 đệ tử, 10 viên đá bảo vệ\nPet bọ cánh cứng hsd 30 ngày\nBúa hắc hường hsd 30 ngày\nCải trang thỏ buma hsd 30 ngày',
 '[{"id":457,"quantity":500,"options":[]},{"id":459,"quantity":10,"options":[]},{"id":1252,"quantity":1,"options":[[50,12],[77,12],[103,12],[93,30]]},{"id":1248,"quantity":1,"options":[[50,12],[77,12],[103,12],[93,30]]},{"id":1254,"quantity":1,"options":[[50,12],[77,12],[103,12],[93,30]]},{"id":987,"quantity":10,"options":[]},{"id":584,"quantity":1,"options":[[50,24],[77,24],[117,15],[93,30]]}]',
 1),
(3, 'Vip 3', 150000, 30, 4, 1, '2026-06-05 00:00:00', '2026-12-05 23:59:59',
 'Nâng cấp VIP 3 bạn sẽ nhận được\n700 thỏi vàng, 10 phiếu giảm giá 80%\nX3 Kinh nghiệm toàn mùa\nThú cưỡi ve sầu xên vĩnh viễn\nTặng 1 đệ tử, 30 viên đá bảo vệ\nPet bọ cánh cứng vĩnh viễn\nBúa hắc hường vĩnh viễn\n2 viên capsule kích hoạt\n10 thẻ đội trưởng vàng\nCải trang thỏ buma vĩnh viễn',
 '[{"id":457,"quantity":700,"options":[]},{"id":459,"quantity":10,"options":[]},{"id":1252,"quantity":1,"options":[[50,12],[77,12],[103,12]]},{"id":1248,"quantity":1,"options":[[50,12],[77,12],[103,12]]},{"id":1254,"quantity":1,"options":[[50,12],[77,12],[103,12]]},{"id":987,"quantity":30,"options":[]},{"id":584,"quantity":1,"options":[[50,24],[77,24],[117,15]]},{"id":1655,"quantity":2,"options":[[30,0]]},{"id":956,"quantity":10,"options":[]}]',
 1),
(4, 'Vip 4', 200000, 30, 4, 0, '2026-06-05 00:00:00', '2026-12-05 23:59:59',
 'Nâng cấp VIP 4 bạn sẽ nhận được\n1000 thỏi vàng, 10 phiếu giảm giá 80%\nX3 Kinh nghiệm toàn mùa\nCải trang hắc mị vĩnh viễn\nTặng 1 đệ tử mabu, 50 viên đá bảo vệ\nTàu ngầm cam 19 vĩnh viễn\nPet rồng nhí vĩnh viễn\n5 viên capsule kích hoạt\n20 thẻ rồng thần',
 '[{"id":457,"quantity":1000,"options":[]},{"id":459,"quantity":10,"options":[]},{"id":568,"quantity":1,"options":[]},{"id":987,"quantity":50,"options":[]},{"id":1554,"quantity":1,"options":[[50,15],[77,15],[103,15],[14,10]]},{"id":1771,"quantity":1,"options":[[50,18],[77,18],[5,18],[14,10],[236,15]]},{"id":1772,"quantity":1,"options":[[50,15],[77,15],[103,15],[236,15]]},{"id":1557,"quantity":1,"options":[[50,25],[77,25],[117,25],[236,25]]},{"id":1655,"quantity":5,"options":[[30,0]]},{"id":1204,"quantity":20,"options":[]}]',
 1);
