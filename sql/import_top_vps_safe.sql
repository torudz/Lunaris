-- Import vào database VPS đang có dữ liệu. Có thể chạy lại nhiều lần.
-- Không DROP/TRUNCATE/DELETE và không đọc, sửa hay thêm dữ liệu account/player.
-- Các bảng score/result/rewards chỉ được tạo cấu trúc, không nhập dữ liệu nhân vật.
-- Nếu VPS đã có lịch/top/quà tùy chỉnh, các dòng hiện có được giữ nguyên.

CREATE TABLE IF NOT EXISTS `events` (
  `code` varchar(50) NOT NULL,
  `start_date` datetime DEFAULT NULL,
  `end_date` datetime DEFAULT NULL,
  PRIMARY KEY (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `top_race_schedule` (
  `id` tinyint unsigned NOT NULL,
  `start_at` datetime NOT NULL,
  `end_at` datetime NOT NULL,
  `claim_until` datetime NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Ưu tiên lịch TOP_RACE sẵn có trên VPS, thêm 3 ngày nhận quà.
INSERT IGNORE INTO `top_race_schedule` (`id`, `start_at`, `end_at`, `claim_until`)
SELECT 1, `start_date`, `end_date`, DATE_ADD(`end_date`, INTERVAL 3 DAY)
FROM `events`
WHERE `code` = 'TOP_RACE' AND `start_date` IS NOT NULL
  AND `end_date` IS NOT NULL AND `start_date` < `end_date`;

-- Dùng lịch mẫu hiện tại nếu VPS chưa có cả top_race_schedule lẫn events.TOP_RACE.
INSERT IGNORE INTO `top_race_schedule` (`id`, `start_at`, `end_at`, `claim_until`)
VALUES (1, '2026-12-21 00:00:00', '2027-01-01 23:59:59', '2027-01-04 23:59:59');

CREATE TABLE IF NOT EXISTS `top_race_rewards` (
  `id` int NOT NULL AUTO_INCREMENT,
  `player_id` int NOT NULL,
  `race_type` varchar(20) NOT NULL,
  `rank_pos` int NOT NULL,
  `item_id` int NOT NULL,
  `quantity` int NOT NULL DEFAULT 1,
  `options_json` text NOT NULL,
  `claimed` tinyint(1) NOT NULL DEFAULT 0,
  `created_at` timestamp NOT NULL DEFAULT current_timestamp(),
  PRIMARY KEY (`id`),
  KEY `idx_player_claimed` (`player_id`, `claimed`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `chi_chi_top` (
  `id` int NOT NULL AUTO_INCREMENT,
  `top_key` varchar(16) NOT NULL,
  `name` varchar(100) NOT NULL,
  `sort_order` int NOT NULL DEFAULT 0,
  `enabled` tinyint(1) NOT NULL DEFAULT 1,
  `preview_at` datetime DEFAULT NULL,
  `start_at` datetime DEFAULT NULL,
  `end_at` datetime DEFAULT NULL,
  `claim_until` datetime DEFAULT NULL,
  `snapshot_at` datetime DEFAULT NULL,
  `finalized_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_chi_chi_top_key` (`top_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `chi_chi_top_score` (
  `top_id` int NOT NULL,
  `player_id` int NOT NULL,
  `score` int NOT NULL DEFAULT 0,
  PRIMARY KEY (`top_id`, `player_id`),
  KEY `idx_chi_chi_top_score_rank` (`top_id`, `score`, `player_id`),
  CONSTRAINT `fk_chi_chi_top_score_top` FOREIGN KEY (`top_id`) REFERENCES `chi_chi_top` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `chi_chi_top_result` (
  `top_id` int NOT NULL,
  `rank_pos` int NOT NULL,
  `player_id` int NOT NULL,
  `score` int NOT NULL,
  PRIMARY KEY (`top_id`, `rank_pos`),
  UNIQUE KEY `uq_chi_chi_top_result_player` (`top_id`, `player_id`),
  CONSTRAINT `fk_chi_chi_top_result_top` FOREIGN KEY (`top_id`) REFERENCES `chi_chi_top` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `chi_chi_top_reward` (
  `id` int NOT NULL AUTO_INCREMENT,
  `top_id` int NOT NULL,
  `rank_from` int NOT NULL,
  `rank_to` int NOT NULL,
  `item_id` int NOT NULL,
  `quantity` int NOT NULL DEFAULT 1,
  `options_json` text NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_chi_chi_top_reward_top` (`top_id`),
  CONSTRAINT `fk_chi_chi_top_reward_top` FOREIGN KEY (`top_id`) REFERENCES `chi_chi_top` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Chỉ thêm top mẫu còn thiếu; ID trên VPS được tự cấp, không đụng ID đã có.
INSERT IGNORE INTO `chi_chi_top`
  (`top_key`, `name`, `sort_order`, `enabled`, `preview_at`, `start_at`, `end_at`, `claim_until`)
VALUES
  ('BOX_2025', 'Hộp quà thiếu nhi', 1, 1,
   '2026-12-15 00:00:00', '2026-12-21 00:00:00', '2026-12-22 00:00:00', '2027-01-04 00:00:00');

-- Hai top chưa chạy được xếp sau TOP_RACE: xem trước 3 ngày, đua 7 ngày, nhận quà 3 ngày.
INSERT IGNORE INTO `chi_chi_top`
  (`top_key`, `name`, `sort_order`, `enabled`, `preview_at`, `start_at`, `end_at`, `claim_until`)
SELECT 'NUOC_MIA', 'Nước mía', 2, 1,
       DATE_ADD(r.end_at, INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 3 DAY), INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 10 DAY), INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 13 DAY), INTERVAL 1 SECOND)
FROM `top_race_schedule` r WHERE r.id = 1;

INSERT IGNORE INTO `chi_chi_top`
  (`top_key`, `name`, `sort_order`, `enabled`, `preview_at`, `start_at`, `end_at`, `claim_until`)
SELECT 'KEM_TRAI_CAY', 'Kem trái cây', 3, 1,
       DATE_ADD(r.end_at, INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 3 DAY), INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 10 DAY), INTERVAL 1 SECOND),
       DATE_ADD(DATE_ADD(r.end_at, INTERVAL 13 DAY), INTERVAL 1 SECOND)
FROM `top_race_schedule` r WHERE r.id = 1;

-- Quà mẫu: thỏi vàng (457). Chỉ thêm hạng còn thiếu, không nhân đôi khi import lại.
INSERT INTO `chi_chi_top_reward`
  (`top_id`, `rank_from`, `rank_to`, `item_id`, `quantity`, `options_json`)
SELECT t.id, tier.rank_from, tier.rank_to, 457, tier.quantity, '[[86,0]]'
FROM `chi_chi_top` t
CROSS JOIN (
  SELECT 1 AS rank_from, 1 AS rank_to, 50 AS quantity
  UNION ALL SELECT 2, 2, 30
  UNION ALL SELECT 3, 3, 20
  UNION ALL SELECT 4, 10, 10
  UNION ALL SELECT 11, 100, 5
) tier
WHERE t.top_key IN ('BOX_2025', 'NUOC_MIA', 'KEM_TRAI_CAY')
  AND NOT EXISTS (
    SELECT 1 FROM `chi_chi_top_reward` existing
    WHERE existing.top_id = t.id
      AND existing.rank_from = tier.rank_from
      AND existing.rank_to = tier.rank_to
      AND existing.item_id = 457
  );
