CREATE TABLE IF NOT EXISTS `event_contribution` (
  `player_id` int(11) NOT NULL,
  `event_code` varchar(50) NOT NULL,
  `points` int(11) NOT NULL DEFAULT 0,
  `snow_points` int(11) NOT NULL DEFAULT 0,
  `checkin_date` date DEFAULT NULL,
  `updated_at` timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp(),
  PRIMARY KEY (`player_id`, `event_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
