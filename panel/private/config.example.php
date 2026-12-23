<?php
declare(strict_types=1);

// Copy to config.php, then fill in the VPS database credentials.
// Panel login uses an active, unbanned game account with account.is_admin = 1.
return [
    'db_host' => '127.0.0.1',
    'db_port' => 3306,
    'db_name' => 'nro',
    'db_user' => 'panel_admin',
    'db_password' => '',
    'timezone' => 'Asia/Ho_Chi_Minh',
    'require_https' => true,
];
