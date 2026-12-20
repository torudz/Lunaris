CREATE TABLE IF NOT EXISTS `player_event_progress` (
  `player_id` int(11) NOT NULL,
  `event_code` varchar(50) NOT NULL,
  `data_json` text NOT NULL,
  `updated_at` timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp(),
  PRIMARY KEY (`player_id`, `event_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
