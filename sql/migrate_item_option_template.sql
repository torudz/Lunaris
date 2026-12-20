INSERT INTO `item_option_template` (`id`, `name`) VALUES
(234, '$(5 món +300% may mắn +50% vàng rơi từ quái)'),
(239, '$[4] Tăng vừa sát thương Masenko'),
(240, '$[5] Tăng mạnh sát thương Masenko'),
(250, 'Cool: +#% sức đánh bản thân và đồng minh'),
(251, 'Hồi HP +#%/10s cho bản thân và đồng minh'),
(252, 'Hạn sử dụng # giờ'),
(253, '# Kilis'),
(254, 'Set Thần hủy diệt Champa'),
(255, '$[2] Tăng vừa phải sát thương lên boss'),
(256, '$[4] Tăng đáng kể sát thương lên boss'),
(257, '$[5] Tăng mạnh sát thương lên boss và tăng đáng kể sức đánh chí mạng'),
(258, 'Dành cho đệ tử 2'),
(259, 'Ngầu +#% giảm sát thương cho người xung quanh'),
(260, '#% cơ hội ra Chống Lạnh'),
(261, 'Sát thương chuẩn (5-10%)'),
(262, 'Wow: Tăng #% Chí mạng cho người xung quanh'),
(263, 'Sát thương cuối +#%'),
(264, 'Hạn sử dụng: #'),
(265, '$[2] Tăng vừa phải sức đánh và sát thương chí mạng'),
(266, '$[4] Tăng đáng kể sức đánh và sát thương chí mạng'),
(267, '$[5] Tăng mạnh sức đánh và sát thương chí mạng'),
(268, 'Set Thần hủy diệt Beerus')
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`);

UPDATE `item_shop_option` SET `option_id` = 253 WHERE `option_id` = 250;
