<?php
declare(strict_types=1);

function h(mixed $value): string {
    return htmlspecialchars((string) $value, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8');
}

$configPath = dirname(__DIR__) . '/private/config.php';
if (!is_file($configPath)) {
    http_response_code(503);
    exit('Panel chưa được cấu hình. Xem panel/README.md.');
}
$config = require $configPath;
date_default_timezone_set($config['timezone'] ?? 'Asia/Ho_Chi_Minh');
if (($config['require_https'] ?? true) && (empty($_SERVER['HTTPS']) || $_SERVER['HTTPS'] === 'off')) {
    http_response_code(403);
    exit('Panel yêu cầu HTTPS.');
}
if (!($config['require_https'] ?? true)
    && !in_array($_SERVER['REMOTE_ADDR'] ?? '', ['127.0.0.1', '::1'], true)) {
    http_response_code(403);
    exit('Chế độ HTTP chỉ cho phép thử trên máy local.');
}
ini_set('session.use_strict_mode', '1');
session_name('nro_panel');
session_set_cookie_params([
    'lifetime' => 0,
    'path' => '/',
    'secure' => !empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off',
    'httponly' => true,
    'samesite' => 'Strict',
]);
session_start();
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('X-Frame-Options: DENY');
header('Referrer-Policy: no-referrer');
header("Content-Security-Policy: default-src 'self'; style-src 'self'; form-action 'self'; frame-ancestors 'none'");

function db(array $config): PDO {
    return new PDO(
        'mysql:host=' . $config['db_host'] . ';port=' . (int) $config['db_port']
            . ';dbname=' . $config['db_name'] . ';charset=utf8mb4',
        $config['db_user'],
        $config['db_password'],
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
         PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
         PDO::ATTR_EMULATE_PREPARES => false]
    );
}

function csrf(): string {
    if (!isset($_SESSION['csrf'])) {
        $_SESSION['csrf'] = bin2hex(random_bytes(32));
    }
    return $_SESSION['csrf'];
}

function requiredInt(string $key, int $min, int $max): int {
    $value = filter_var($_POST[$key] ?? null, FILTER_VALIDATE_INT);
    if ($value === false || $value === null || $value < $min || $value > $max) {
        throw new InvalidArgumentException("Giá trị $key phải từ $min đến $max.");
    }
    return $value;
}

function dateValue(string $key, bool $optional = false): ?string {
    $value = trim((string) ($_POST[$key] ?? ''));
    if ($optional && $value === '') {
        return null;
    }
    if (!preg_match('/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/', $value)) {
        throw new InvalidArgumentException("Thời gian $key không hợp lệ.");
    }
    $date = DateTimeImmutable::createFromFormat('!Y-m-d\TH:i', $value);
    if (!$date || $date->format('Y-m-d\TH:i') !== $value) {
        throw new InvalidArgumentException("Thời gian $key không hợp lệ.");
    }
    return $date->format('Y-m-d H:i:00');
}

function validateSchedule(?string $preview, string $start, string $end, string $claim): void {
    if (($preview !== null && $preview > $start) || $start >= $end || $end >= $claim) {
        throw new InvalidArgumentException('Cần: xem trước ≤ bắt đầu < kết thúc < hạn nhận quà.');
    }
}

function audit(PDO $pdo, string $action, array $details): void {
    $stmt = $pdo->prepare('INSERT INTO panel_audit_log (actor, action, details, ip_address) VALUES (?, ?, ?, ?)');
    $stmt->execute([
        (string) $_SESSION['user'], $action,
        json_encode($details, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR),
        (string) ($_SERVER['REMOTE_ADDR'] ?? ''),
    ]);
}

function verifyAdminPassword(PDO $pdo): void {
    $password = (string) ($_POST['admin_password'] ?? '');
    $stmt = $pdo->prepare('SELECT password, is_admin, ban, active FROM account WHERE id=?');
    $stmt->execute([(int) $_SESSION['account_id']]);
    $admin = $stmt->fetch();
    if (!$admin || (int) $admin['is_admin'] !== 1 || (int) $admin['ban'] !== 0
        || (int) $admin['active'] !== 1 || !hash_equals((string) $admin['password'], $password)) {
        throw new InvalidArgumentException('Mật khẩu admin không đúng.');
    }
}

require_once dirname(__DIR__) . '/private/shop_admin.php';
require_once dirname(__DIR__) . '/private/map_admin.php';
require_once dirname(__DIR__) . '/private/listing.php';

function redirectTo(string $tab, string $message, array $params = []): never {
    $_SESSION['flash'] = $message;
    header('Location: ?' . http_build_query(['tab' => $tab] + $params), true, 303);
    exit;
}

try {
    $pdo = db($config);
} catch (Throwable $e) {
    error_log('NRO panel DB connection: ' . $e->getMessage());
    http_response_code(503);
    exit('Không kết nối được cơ sở dữ liệu game.');
}

$error = null;
if ($_SERVER['REQUEST_METHOD'] === 'POST' && ($_POST['action'] ?? '') === 'login') {
    if (!hash_equals(csrf(), (string) ($_POST['csrf'] ?? ''))) {
        $error = 'Phiên đăng nhập không hợp lệ.';
    } else {
        $ip = (string) ($_SERVER['REMOTE_ADDR'] ?? '');
        $user = trim((string) ($_POST['user'] ?? ''));
        $password = (string) ($_POST['password'] ?? '');
        try {
            $pdo->beginTransaction();
            $pdo->prepare('INSERT IGNORE INTO panel_login_guard (ip_address) VALUES (?)')->execute([$ip]);
            $guardStmt = $pdo->prepare('SELECT failures, locked_until > NOW() AS locked, locked_until IS NOT NULL AND locked_until <= NOW() AS expired FROM panel_login_guard WHERE ip_address=? FOR UPDATE');
            $guardStmt->execute([$ip]);
            $guard = $guardStmt->fetch();
            if ($guard && (int) $guard['locked'] === 1) {
                $error = 'Quá nhiều lần đăng nhập sai. Hãy thử lại sau một phút.';
            } else {
                $failures = $guard && (int) $guard['expired'] === 1 ? 0 : (int) ($guard['failures'] ?? 0);
                $account = null;
                if ($user !== '' && strlen($user) <= 20 && $password !== '' && strlen($password) <= 100) {
                    $stmt = $pdo->prepare('SELECT id, username, password, is_admin, ban, active FROM account WHERE username=? LIMIT 1');
                    $stmt->execute([$user]);
                    $account = $stmt->fetch();
                }
                $valid = $account && (int) $account['is_admin'] === 1
                    && (int) $account['ban'] === 0 && (int) $account['active'] === 1
                    && hash_equals((string) $account['password'], $password);
                if ($valid) {
                    $pdo->prepare('DELETE FROM panel_login_guard WHERE ip_address=?')->execute([$ip]);
                    $pdo->commit();
                    session_regenerate_id(true);
                    $_SESSION['account_id'] = (int) $account['id'];
                    $_SESSION['user'] = (string) $account['username'];
                    $_SESSION['credential_hash'] = hash('sha256', (string) $account['password']);
                    $_SESSION['last_activity'] = time();
                    $_SESSION['csrf'] = bin2hex(random_bytes(32));
                    redirectTo('dashboard', 'Đã đăng nhập bằng tài khoản admin game.');
                }
                $failures++;
                $pdo->prepare('UPDATE panel_login_guard SET failures=?, locked_until=CASE WHEN ? >= 5 THEN DATE_ADD(NOW(), INTERVAL 1 MINUTE) ELSE NULL END WHERE ip_address=?')
                    ->execute([$failures, $failures, $ip]);
                $error = 'Tài khoản hoặc mật khẩu không đúng, hoặc tài khoản không có quyền admin.';
            }
            $pdo->commit();
        } catch (Throwable $e) {
            if ($pdo->inTransaction()) $pdo->rollBack();
            error_log('NRO panel login: ' . $e->getMessage());
            $error = 'Không đăng nhập được. Kiểm tra DB và bảng panel_login_guard.';
        }
    }
}

if (!empty($_SESSION['account_id'])) {
    if (time() - (int) ($_SESSION['last_activity'] ?? 0) > 1800) {
        unset($_SESSION['account_id'], $_SESSION['user'], $_SESSION['credential_hash'], $_SESSION['last_activity']);
    } else {
        $stmt = $pdo->prepare('SELECT username, password, is_admin, ban, active FROM account WHERE id=? LIMIT 1');
        $stmt->execute([(int) $_SESSION['account_id']]);
        $account = $stmt->fetch();
        if (!$account || (int) $account['is_admin'] !== 1 || (int) $account['ban'] !== 0 || (int) $account['active'] !== 1
            || !hash_equals((string) ($_SESSION['credential_hash'] ?? ''), hash('sha256', (string) $account['password']))) {
            unset($_SESSION['account_id'], $_SESSION['user'], $_SESSION['credential_hash'], $_SESSION['last_activity']);
        } else {
            $_SESSION['user'] = (string) $account['username'];
            $_SESSION['last_activity'] = time();
        }
    }
}

if (empty($_SESSION['account_id'])) {
    unset($_SESSION['user']);
    ?><!doctype html><html lang="vi"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Đăng nhập · NRO Control</title><link rel="stylesheet" href="style.css?v=2"><link rel="stylesheet" href="theme.css?v=6"></head><body class="login-page"><main class="login-layout"><section class="login-intro"><div class="brand"><div class="brand-mark">N</div><div><strong>NRO Control</strong><span>SERVER ADMIN</span></div></div><div><p class="eyebrow">TRUNG TÂM QUẢN TRỊ</p><h1>Điều khiển server<br>ở một nơi.</h1><p>Theo dõi trạng thái game, quản lý rate, sự kiện và bảo trì với tài khoản admin của anh.</p></div><small>Chỉ tài khoản game có quyền <code>is_admin = 1</code> mới truy cập được.</small></section><section class="login-card"><div class="login-card-head"><div class="login-mark">N</div><p class="eyebrow">ĐĂNG NHẬP ADMIN</p><h2>Chào mừng trở lại</h2><p>Sử dụng tài khoản và mật khẩu đăng nhập game.</p></div><?php if ($error): ?><p class="alert error"><?= h($error) ?></p><?php endif; ?><form method="post"><input type="hidden" name="action" value="login"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><label>Tên tài khoản game<input name="user" maxlength="20" required autocomplete="username" placeholder="Nhập tài khoản admin"></label><label>Mật khẩu game<input name="password" type="password" maxlength="100" required autocomplete="current-password" placeholder="Nhập mật khẩu"></label><button class="primary">Vào bảng điều khiển <span aria-hidden="true">→</span></button></form><small class="login-foot">Tài khoản phải đang hoạt động và không bị khóa.</small></section></main></body></html><?php
    exit;
}

require_once dirname(__DIR__) . '/private/catalog.php';
if (isset($_GET['asset']) && $_GET['asset'] === 'item_icon') {
    $iconId = filter_var($_GET['id'] ?? null, FILTER_VALIDATE_INT);
    sendItemIcon($iconId === false || $iconId === null ? -1 : $iconId);
}
if (isset($_GET['api']) && $_GET['api'] === 'catalog') {
    $catalogType = is_string($_GET['type'] ?? null) ? $_GET['type'] : '';
    $catalogQuery = is_string($_GET['q'] ?? null) ? trim($_GET['q']) : '';
    sendCatalogSearch($pdo, $catalogType, $catalogQuery);
}

if ($_SERVER['REQUEST_METHOD'] === 'POST') {
    if (!hash_equals(csrf(), (string) ($_POST['csrf'] ?? ''))) {
        http_response_code(403);
        exit('CSRF không hợp lệ.');
    }
    if (($_POST['action'] ?? '') === 'logout') {
        $_SESSION = [];
        session_destroy();
        header('Location: ./', true, 303);
        exit;
    }
}

$tab = (string) ($_GET['tab'] ?? 'rates');
if (!in_array($tab, ['dashboard', 'maintenance', 'rates', 'tops', 'race', 'rankings', 'accounts', 'players', 'finance', 'notices', 'shops', 'items', 'maps', 'audit'], true)) {
    $tab = 'dashboard';
}
$listSort = listSort($_GET);
$listDirection = $listSort === 'desc' ? 'DESC' : 'ASC';
try {
    if ($_SERVER['REQUEST_METHOD'] === 'POST') {
        $action = (string) ($_POST['action'] ?? '');
        switch ($action) {
            case 'map_template_save':
                saveMapTemplate($pdo);
            case 'shop_save':
            case 'shop_tab_save':
            case 'shop_item_save':
            case 'shop_option_save':
            case 'shop_option_delete':
            case 'item_template_save':
            case 'option_template_save':
                handleShopAdminAction($pdo, $action);
            case 'notice_save':
                $id = requiredInt('notice_id', 0, PHP_INT_MAX);
                $title = trim((string) ($_POST['title'] ?? ''));
                $body = trim((string) ($_POST['body'] ?? ''));
                if ($title === '' || mb_strlen($title) > 80 || $body === '' || mb_strlen($body) > 2000) {
                    throw new InvalidArgumentException('Tiêu đề 1–80 ký tự, nội dung 1–2000 ký tự.');
                }
                if (preg_match('/[\x{10000}-\x{10FFFF}]/u', $title . $body)) {
                    throw new InvalidArgumentException('Bảng notify hiện dùng UTF-8 cũ; nội dung không thể chứa emoji.');
                }
                $pdo->beginTransaction();
                $before = null;
                if ($id) {
                    $stmt = $pdo->prepare('SELECT name,`text` FROM notify WHERE id=? FOR UPDATE');
                    $stmt->execute([$id]);
                    $before = $stmt->fetch();
                    if (!$before) throw new InvalidArgumentException('Không tìm thấy thông báo.');
                    $pdo->prepare('UPDATE notify SET name=?,`text`=? WHERE id=?')->execute([$title, $body, $id]);
                } else {
                    $pdo->prepare('INSERT INTO notify (name,`text`) VALUES (?,?)')->execute([$title, $body]);
                    $id = (int) $pdo->lastInsertId();
                }
                audit($pdo, 'notice_save', ['id'=>$id, 'before'=>$before, 'after'=>['name'=>$title, 'text'=>$body]]);
                $pdo->commit();
                redirectTo('notices', 'Đã lưu thông báo #' . $id . '.');
            case 'notice_delete':
                $id = requiredInt('notice_id', 1, PHP_INT_MAX);
                verifyAdminPassword($pdo);
                $pdo->beginTransaction();
                $stmt = $pdo->prepare('SELECT name,`text` FROM notify WHERE id=? FOR UPDATE');
                $stmt->execute([$id]);
                $before = $stmt->fetch();
                if (!$before) throw new InvalidArgumentException('Không tìm thấy thông báo.');
                $pdo->prepare('DELETE FROM notify WHERE id=?')->execute([$id]);
                audit($pdo, 'notice_delete', ['id'=>$id, 'before'=>$before]);
                $pdo->commit();
                redirectTo('notices', 'Đã xóa thông báo #' . $id . '.');
            case 'account_update':
                $accountId = requiredInt('account_id', 1, PHP_INT_MAX);
                $field = (string) ($_POST['field'] ?? '');
                $limits = ['active' => 1, 'is_admin' => 1, 'vnd' => 2147483647,
                    'tongnap' => 2147483647, 'thoi_vang' => 2147483647,
                    'luotquay' => 2147483647, 'vang' => PHP_INT_MAX];
                if (!array_key_exists($field, $limits)) {
                    throw new InvalidArgumentException('Trường tài khoản không được phép sửa.');
                }
                $value = requiredInt('value', 0, $limits[$field]);
                $oldValue = requiredInt('old_value', 0, $limits[$field]);
                $reason = trim((string) ($_POST['reason'] ?? ''));
                if ($reason === '' || mb_strlen($reason) > 200) {
                    throw new InvalidArgumentException('Cần nhập lý do từ 1 đến 200 ký tự.');
                }
                verifyAdminPassword($pdo);
                $pdo->beginTransaction();
                $stmt = $pdo->prepare('SELECT id,username,ban,is_admin,active,vnd,tongnap,thoi_vang,luotquay,vang FROM account WHERE id=? FOR UPDATE');
                $stmt->execute([$accountId]);
                $target = $stmt->fetch();
                if (!$target) {
                    throw new InvalidArgumentException('Không tìm thấy tài khoản.');
                }
                if ($accountId === (int) $_SESSION['account_id']) {
                    throw new InvalidArgumentException('Không tự sửa tài khoản admin đang đăng nhập.');
                }
                if ((int) $target[$field] !== $oldValue || $value === $oldValue) {
                    throw new InvalidArgumentException('Giá trị đã thay đổi hoặc trùng giá trị hiện tại. Tải lại trang.');
                }
                if (!in_array($field, ['active', 'is_admin'], true) && (int) $target['ban'] !== 1) {
                    throw new InvalidArgumentException('Hãy khóa tài khoản trước khi sửa tiền, vàng hoặc lượt quay để tránh ghi đè dữ liệu phiên đang online.');
                }
                if (!in_array($field, ['active', 'is_admin'], true)) {
                    $kickStmt = $pdo->prepare("SELECT processed_at,result FROM panel_account_action WHERE account_id=? AND action='KICK' ORDER BY id DESC LIMIT 1");
                    $kickStmt->execute([$accountId]);
                    $kick = $kickStmt->fetch();
                    if (!$kick || !$kick['processed_at'] || !in_array($kick['result'], ['KICKED', 'OFFLINE'], true)) {
                        throw new InvalidArgumentException('Chờ server xác nhận đã đăng xuất tài khoản trước khi sửa tài sản. Nếu chưa có lệnh, hãy mở khóa rồi khóa lại.');
                    }
                }
                if ($field === 'is_admin' && $value === 1 && ((int) $target['ban'] === 1 || (int) $target['active'] !== 1)) {
                    throw new InvalidArgumentException('Chỉ cấp quyền admin cho tài khoản đang hoạt động và không bị khóa.');
                }
                if ($field === 'is_admin' && (int) $target['is_admin'] === 1 && $value === 0) {
                    $adminCount = (int) $pdo->query('SELECT COUNT(*) FROM account WHERE is_admin=1')->fetchColumn();
                    if ($adminCount <= 1) {
                        throw new InvalidArgumentException('Không thể bỏ quyền admin cuối cùng.');
                    }
                }
                $pdo->prepare('UPDATE account SET `' . $field . '`=?, update_time=NOW() WHERE id=?')->execute([$value, $accountId]);
                if ($field === 'active' && $value === 0) {
                    $pdo->prepare("INSERT INTO panel_account_action (account_id, action) VALUES (?, 'KICK')")->execute([$accountId]);
                }
                audit($pdo, 'account_update', ['account_id' => $accountId, 'username' => $target['username'],
                    'field' => $field, 'before' => $oldValue, 'after' => $value, 'reason' => $reason]);
                $pdo->commit();
                redirectTo('accounts', 'Đã cập nhật tài khoản #' . $accountId . '.', ['id' => $accountId]);
            case 'account_ban':
                $accountId = requiredInt('account_id', 1, PHP_INT_MAX);
                $ban = (string) ($_POST['ban'] ?? '');
                if (!in_array($ban, ['0', '1'], true)) {
                    throw new InvalidArgumentException('Trạng thái tài khoản không hợp lệ.');
                }
                $reason = trim((string) ($_POST['reason'] ?? ''));
                if (($ban === '1' && $reason === '') || mb_strlen($reason) > 200) {
                    throw new InvalidArgumentException('Khóa tài khoản cần lý do từ 1 đến 200 ký tự.');
                }
                $returnQuery = trim((string) ($_POST['return_q'] ?? ''));
                $returnPage = max(1, min(10000, (int) ($_POST['return_page'] ?? 1)));
                $returnId = (int) ($_POST['return_id'] ?? 0);
                $pdo->beginTransaction();
                $stmt = $pdo->prepare('SELECT id, username, is_admin, ban FROM account WHERE id=? FOR UPDATE');
                $stmt->execute([$accountId]);
                $target = $stmt->fetch();
                if (!$target) {
                    throw new InvalidArgumentException('Không tìm thấy tài khoản.');
                }
                if ((int) $target['is_admin'] === 1 || $accountId === (int) $_SESSION['account_id']) {
                    throw new InvalidArgumentException('Panel không cho khóa hoặc sửa tài khoản admin.');
                }
                if ((int) $target['ban'] === (int) $ban) {
                    throw new InvalidArgumentException('Tài khoản đã ở trạng thái này.');
                }
                $pdo->prepare('UPDATE account SET ban=? WHERE id=? AND is_admin=0')
                    ->execute([(int) $ban, $accountId]);
                if ($ban === '1') {
                    $pdo->prepare("INSERT INTO panel_account_action (account_id, action) VALUES (?, 'KICK')")
                        ->execute([$accountId]);
                } else {
                    $pdo->prepare("UPDATE panel_account_action SET processed_at=NOW(), result='CANCELLED' WHERE account_id=? AND processed_at IS NULL")
                        ->execute([$accountId]);
                }
                audit($pdo, $ban === '1' ? 'account_ban' : 'account_unban', [
                    'account_id' => $accountId, 'username' => $target['username'], 'reason' => $reason,
                ]);
                $pdo->commit();
                redirectTo('accounts', $ban === '1'
                    ? 'Đã khóa tài khoản. Nếu đang online, server sẽ đăng xuất người chơi.'
                    : 'Đã mở khóa tài khoản.', ['q' => $returnQuery, 'page' => $returnPage]
                        + ($returnId === $accountId ? ['id' => $accountId] : []));
            case 'maintenance':
                $enabled = (string) ($_POST['enabled'] ?? '');
                if (!in_array($enabled, ['0', '1'], true)) {
                    throw new InvalidArgumentException('Trạng thái bảo trì không hợp lệ.');
                }
                if ($enabled === '1' && ($_POST['confirm'] ?? '') !== '1') {
                    throw new InvalidArgumentException('Cần xác nhận trước khi đăng xuất người chơi.');
                }
                $notice = trim((string) ($_POST['notice'] ?? ''));
                if ($notice === '' || mb_strlen($notice) > 180) {
                    throw new InvalidArgumentException('Thông báo bảo trì cần từ 1 đến 180 ký tự.');
                }
                $pdo->beginTransaction();
                $pdo->prepare('UPDATE server_maintenance SET enabled=?, notice=?, updated_at=NOW() WHERE id=1')
                    ->execute([(int) $enabled, $notice]);
                audit($pdo, 'maintenance', ['enabled' => (int) $enabled, 'notice' => $notice]);
                $pdo->commit();
                redirectTo('maintenance', $enabled === '1'
                    ? 'Đã gửi lệnh bật bảo trì. Server sẽ chặn đăng nhập và đăng xuất người chơi đang online.'
                    : 'Đã gửi lệnh tắt bảo trì. Server sẽ cho đăng nhập lại.');
            case 'rates':
                $rates = [
                    'exp_fixed' => requiredInt('exp_fixed', 1, 100),
                    'exp_bonus' => requiredInt('exp_bonus', 1, 127),
                    'all_rate' => requiredInt('all_rate', 1, 100),
                    'drop_rate' => requiredInt('drop_rate', 1, 100),
                    'gold_rate' => requiredInt('gold_rate', 1, 100),
                ];
                $pdo->beginTransaction();
                $pdo->prepare('UPDATE server_rate_config SET exp_fixed=?, exp_bonus=?, all_rate=?, drop_rate=?, gold_rate=? WHERE id=1')
                    ->execute(array_values($rates));
                audit($pdo, 'rates', $rates);
                $pdo->commit();
                redirectTo('rates', 'Đã lưu. Server nhận rate mới trong khoảng 10 giây.');
            case 'race':
                $start = dateValue('start_at');
                $end = dateValue('end_at');
                $claim = dateValue('claim_until');
                validateSchedule(null, $start, $end, $claim);
                $pdo->beginTransaction();
                $stmt = $pdo->query('SELECT start_at FROM top_race_schedule WHERE id=1 FOR UPDATE');
                $current = $stmt->fetch();
                if ($current && $current['start_at'] <= date('Y-m-d H:i:s')) {
                    throw new InvalidArgumentException('Đua Top đã bắt đầu; không sửa lịch đang hoặc đã chạy.');
                }
                $overlap = $pdo->prepare('SELECT COUNT(*) FROM chi_chi_top WHERE enabled=1 AND start_at < ? AND end_at > ?');
                $overlap->execute([$end, $start]);
                if ((int) $overlap->fetchColumn() > 0) {
                    throw new InvalidArgumentException('Lịch Đua Top trùng với Top Chi Chi đang bật.');
                }
                $pdo->prepare('INSERT INTO top_race_schedule (id,start_at,end_at,claim_until) VALUES (1,?,?,?) ON DUPLICATE KEY UPDATE start_at=VALUES(start_at),end_at=VALUES(end_at),claim_until=VALUES(claim_until)')
                    ->execute([$start, $end, $claim]);
                audit($pdo, 'race_schedule', compact('start', 'end', 'claim'));
                $pdo->commit();
                redirectTo('race', 'Đã lưu lịch Đua Top.');
            case 'top_save':
                $id = requiredInt('id', 0, PHP_INT_MAX);
                $key = strtoupper(trim((string) ($_POST['top_key'] ?? '')));
                $name = trim((string) ($_POST['name'] ?? ''));
                if (!preg_match('/^[A-Z0-9_]{1,16}$/', $key) || $name === '' || mb_strlen($name) > 100) {
                    throw new InvalidArgumentException('Top key chỉ gồm A-Z, 0-9, _ (tối đa 16); tên tối đa 100 ký tự.');
                }
                $preview = dateValue('preview_at', true);
                $start = dateValue('start_at');
                $end = dateValue('end_at');
                $claim = dateValue('claim_until');
                validateSchedule($preview, $start, $end, $claim);
                if ($start <= date('Y-m-d H:i:s')) {
                    throw new InvalidArgumentException('Panel chỉ tạo hoặc sửa lịch top chưa bắt đầu.');
                }
                $sort = requiredInt('sort_order', 0, 10000);
                $enabled = isset($_POST['enabled']) ? 1 : 0;
                $pdo->beginTransaction();
                if ($enabled) {
                    $overlap = $pdo->prepare('SELECT COUNT(*) FROM top_race_schedule WHERE id=1 AND start_at < ? AND end_at > ?');
                    $overlap->execute([$end, $start]);
                    if ((int) $overlap->fetchColumn() > 0) {
                        throw new InvalidArgumentException('Lịch top trùng với Đua Top.');
                    }
                }
                if ($id) {
                    $stmt = $pdo->prepare('SELECT start_at,snapshot_at,finalized_at FROM chi_chi_top WHERE id=? FOR UPDATE');
                    $stmt->execute([$id]);
                    $current = $stmt->fetch();
                    if (!$current || $current['snapshot_at'] !== null || $current['finalized_at'] !== null
                        || ($current['start_at'] !== null && $current['start_at'] <= date('Y-m-d H:i:s'))) {
                        throw new InvalidArgumentException('Top đã bắt đầu hoặc chốt điểm; không thể sửa.');
                    }
                    $pdo->prepare('UPDATE chi_chi_top SET top_key=?,name=?,sort_order=?,enabled=?,preview_at=?,start_at=?,end_at=?,claim_until=? WHERE id=?')
                        ->execute([$key, $name, $sort, $enabled, $preview, $start, $end, $claim, $id]);
                } else {
                    $pdo->prepare('INSERT INTO chi_chi_top (top_key,name,sort_order,enabled,preview_at,start_at,end_at,claim_until) VALUES (?,?,?,?,?,?,?,?)')
                        ->execute([$key, $name, $sort, $enabled, $preview, $start, $end, $claim]);
                    $id = (int) $pdo->lastInsertId();
                }
                audit($pdo, 'top_save', compact('id', 'key', 'name', 'preview', 'start', 'end', 'claim', 'enabled'));
                $pdo->commit();
                redirectTo('tops', 'Đã lưu top #' . $id . '.');
            case 'reward_add':
            case 'reward_delete':
                $topId = requiredInt('top_id', 1, PHP_INT_MAX);
                $pdo->beginTransaction();
                $stmt = $pdo->prepare('SELECT start_at,snapshot_at,finalized_at FROM chi_chi_top WHERE id=? FOR UPDATE');
                $stmt->execute([$topId]);
                $top = $stmt->fetch();
                if (!$top || $top['snapshot_at'] !== null || $top['finalized_at'] !== null
                    || ($top['start_at'] !== null && $top['start_at'] <= date('Y-m-d H:i:s'))) {
                    throw new InvalidArgumentException('Chỉ sửa quà trước khi top bắt đầu.');
                }
                if ($action === 'reward_add') {
                    $from = requiredInt('rank_from', 1, 100);
                    $to = requiredInt('rank_to', $from, 100);
                    $item = requiredInt('item_id', 1, 32767);
                    $quantity = requiredInt('quantity', 1, 1000000);
                    $raw = trim((string) ($_POST['options_json'] ?? '[]'));
                    $options = json_decode($raw, true, 32, JSON_THROW_ON_ERROR);
                    if (!is_array($options) || ($options !== [] && array_keys($options) !== range(0, count($options) - 1))) {
                        throw new InvalidArgumentException('Options phải là mảng JSON.');
                    }
                    $optionCheck = $pdo->prepare('SELECT 1 FROM item_option_template WHERE id=?');
                    foreach ($options as $pair) {
                        if (!is_array($pair) || count($pair) !== 2 || !is_int($pair[0]) || !is_int($pair[1])) {
                            throw new InvalidArgumentException('Mỗi option phải có dạng [id, giá trị].');
                        }
                        $optionCheck->execute([$pair[0]]);
                        if (!$optionCheck->fetchColumn()) {
                            throw new InvalidArgumentException('Option #' . $pair[0] . ' không tồn tại trong item_option_template.');
                        }
                    }
                    $check = $pdo->prepare('SELECT id FROM item_template WHERE id=?');
                    $check->execute([$item]);
                    if (!$check->fetch()) {
                        throw new InvalidArgumentException('Item ID không tồn tại trong item_template.');
                    }
                    $pdo->prepare('INSERT INTO chi_chi_top_reward (top_id,rank_from,rank_to,item_id,quantity,options_json) VALUES (?,?,?,?,?,?)')
                        ->execute([$topId, $from, $to, $item, $quantity, json_encode($options, JSON_THROW_ON_ERROR)]);
                    audit($pdo, 'reward_add', compact('topId', 'from', 'to', 'item', 'quantity', 'options'));
                } else {
                    $rewardId = requiredInt('reward_id', 1, PHP_INT_MAX);
                    $stmt = $pdo->prepare('DELETE FROM chi_chi_top_reward WHERE id=? AND top_id=?');
                    $stmt->execute([$rewardId, $topId]);
                    if ($stmt->rowCount() !== 1) {
                        throw new InvalidArgumentException('Không tìm thấy quà cần xóa.');
                    }
                    audit($pdo, 'reward_delete', compact('topId', 'rewardId'));
                }
                $pdo->commit();
                redirectTo('tops', 'Đã lưu phần thưởng.');
            default:
                throw new InvalidArgumentException('Thao tác không hợp lệ.');
        }
    }
    $rates = $pdo->query('SELECT * FROM server_rate_config WHERE id=1')->fetch();
    $maintenance = $pdo->query('SELECT * FROM server_maintenance WHERE id=1')->fetch();
    $tops = $pdo->query('SELECT * FROM chi_chi_top ORDER BY sort_order,id')->fetchAll();
    $rewards = $pdo->query('SELECT r.*,t.name AS top_name,i.NAME AS item_name,i.icon_id AS item_icon_id FROM chi_chi_top_reward r JOIN chi_chi_top t ON t.id=r.top_id LEFT JOIN item_template i ON i.id=r.item_id ORDER BY t.sort_order,r.rank_from,r.id')->fetchAll();
    $race = $pdo->query('SELECT * FROM top_race_schedule WHERE id=1')->fetch();
    $accountRows = [];
    $accountSearch = '';
    $accountTotal = 0;
    $accountPage = 1;
    $accountPages = 1;
    $accountDetail = null;
    $accountKick = null;
    if ($tab === 'accounts') {
        $detailId = filter_var($_GET['id'] ?? null, FILTER_VALIDATE_INT);
        if ($detailId !== false && $detailId !== null && $detailId > 0) {
            $detailStmt = $pdo->prepare('SELECT id,username,ban,is_admin,active,vnd,tongnap,thoi_vang,luotquay,vang,create_time,last_time_login,last_time_logout FROM account WHERE id=?');
            $detailStmt->execute([$detailId]);
            $accountDetail = $detailStmt->fetch() ?: null;
            if ($accountDetail) {
                $kickStmt = $pdo->prepare("SELECT processed_at,result FROM panel_account_action WHERE account_id=? AND action='KICK' ORDER BY id DESC LIMIT 1");
                $kickStmt->execute([$detailId]);
                $accountKick = $kickStmt->fetch() ?: null;
            }
        }
        $accountSearch = trim((string) ($_GET['q'] ?? ''));
        if (mb_strlen($accountSearch) > 50) {
            throw new InvalidArgumentException('Từ khóa tìm kiếm tối đa 50 ký tự.');
        }
        $accountPage = listPage($_GET);
        $filter = $accountSearch !== '' ? ' WHERE a.username LIKE ? OR a.id = ?' : '';
        $idSearch = ctype_digit($accountSearch) ? (int) $accountSearch : -1;
        $count = $pdo->prepare('SELECT COUNT(*) FROM account a' . $filter);
        $params = $accountSearch !== '' ? ['%' . $accountSearch . '%', $idSearch] : [];
        $count->execute($params);
        $accountTotal = (int) $count->fetchColumn();
        $accountPages = max(1, (int) ceil($accountTotal / 25));
        $accountPage = min($accountPage, $accountPages);
        $list = $pdo->prepare('SELECT a.id,a.username,a.is_admin,a.ban,a.active,a.create_time,a.last_time_login,a.last_time_logout, '
            . '(SELECT p.name FROM player p WHERE p.account_id=a.id ORDER BY p.id LIMIT 1) AS character_name '
            . 'FROM account a' . $filter . ' ORDER BY a.id ' . $listDirection . ' LIMIT 25 OFFSET ?');
        $position = 1;
        foreach ($params as $param) {
            $list->bindValue($position++, $param, is_int($param) ? PDO::PARAM_INT : PDO::PARAM_STR);
        }
        $list->bindValue($position, ($accountPage - 1) * 25, PDO::PARAM_INT);
        $list->execute();
        $accountRows = $list->fetchAll();
    }
    $playerRows = [];
    $playerBounds = listBounds(0, 1, 25);
    if ($tab === 'players') {
        $playerSearch = trim((string) ($_GET['q'] ?? ''));
        if (mb_strlen($playerSearch) > 50) throw new InvalidArgumentException('Từ khóa tối đa 50 ký tự.');
        $needle = '%' . $playerSearch . '%';
        $filter = ' FROM player p LEFT JOIN account a ON a.id=p.account_id WHERE p.name LIKE ? OR a.username LIKE ? OR p.id=?';
        [$playerRows,$playerBounds] = fetchPaged($pdo, 'SELECT COUNT(*)' . $filter,
            'SELECT p.id,p.name,p.account_id,p.gender,p.create_time,a.username,a.ban,a.active' . $filter
                . ' ORDER BY p.id ' . $listDirection,
            [$needle,$needle,ctype_digit($playerSearch) ? (int)$playerSearch : -1], listPage($_GET), 25);
    }
    $financeRows = [];
    $financeBounds = listBounds(0, 1, 25);
    if ($tab === 'finance') {
        $financeType = (string) ($_GET['type'] ?? 'bank');
        if (!in_array($financeType, ['bank', 'card'], true)) $financeType = 'bank';
        $financeSearch = trim((string) ($_GET['q'] ?? ''));
        if (mb_strlen($financeSearch) > 50) throw new InvalidArgumentException('Từ khóa tối đa 50 ký tự.');
        if ($financeType === 'bank') {
            $filter = ' FROM bank_transfers WHERE username LIKE ? OR transaction_id=?';
            $select = 'SELECT id,transaction_id AS reference,username,amount,status,is_credited,created_at AS happened_at';
        } else {
            $filter = ' FROM payments WHERE name LIKE ? OR refNo=?';
            $select = 'SELECT id,refNo AS reference,name AS username,final_credited_amount AS amount,status_text AS status,is_credited,`date` AS happened_at';
        }
        [$financeRows,$financeBounds] = fetchPaged($pdo, 'SELECT COUNT(*)' . $filter,
            $select . $filter . ' ORDER BY id ' . $listDirection,
            ['%' . $financeSearch . '%', $financeSearch], listPage($_GET), 25);
    }
    $noticeRows = [];
    $noticeBounds = listBounds(0, 1, 20);
    if ($tab === 'notices') {
        [$noticeRows,$noticeBounds] = fetchPaged($pdo, 'SELECT COUNT(*) FROM notify',
            'SELECT id,name,`text` FROM notify ORDER BY id ' . $listDirection,
            [], listPage($_GET), 20);
    }
    $itemRows = [];
    $itemBounds = listBounds(0, 1, 25);
    $itemDetail = null;
    if ($tab === 'items') {
        $itemSearch = trim((string) ($_GET['q'] ?? ''));
        if (mb_strlen($itemSearch) > 50) throw new InvalidArgumentException('Từ khóa tối đa 50 ký tự.');
        $filter = ' FROM item_template WHERE NAME LIKE ? OR id=?';
        [$itemRows,$itemBounds] = fetchPaged($pdo, 'SELECT COUNT(*)' . $filter,
            'SELECT id,NAME,description,TYPE,gender,gold,gem,icon_id' . $filter . ' ORDER BY id ' . $listDirection,
            ['%' . $itemSearch . '%', ctype_digit($itemSearch) ? (int)$itemSearch : -1], listPage($_GET), 25);
        $itemId = filter_var($_GET['id'] ?? null, FILTER_VALIDATE_INT);
        if ($itemId !== false && $itemId !== null && $itemId >= 0) {
            $stmt = $pdo->prepare('SELECT * FROM item_template WHERE id=?');
            $stmt->execute([$itemId]);
            $itemDetail = $stmt->fetch() ?: null;
        }
    }
    $shopPage = $tab === 'shops' ? loadShopAdminPage($pdo, $_GET) : null;
    $mapRows = [];
    $mapBounds = listBounds(0, 1, 25);
    $mapDetail = null;
    $mapSearch = '';
    $mobTemplates = [];
    $npcTemplates = [];
    if ($tab === 'maps') {
        $mapSearch = trim((string) ($_GET['q'] ?? ''));
        if (mb_strlen($mapSearch) > 55) throw new InvalidArgumentException('Từ khóa tối đa 55 ký tự.');
        $mapFilter = ' FROM map_template WHERE NAME LIKE ? OR id=?';
        [$mapRows,$mapBounds] = fetchPaged($pdo, 'SELECT COUNT(*)' . $mapFilter,
            'SELECT id,NAME,zones,max_player,type,planet_id,mobs,npcs' . $mapFilter . ' ORDER BY id ' . $listDirection,
            ['%' . $mapSearch . '%', ctype_digit($mapSearch) ? (int) $mapSearch : -1], listPage($_GET), 25);
        $mapId = filter_var($_GET['id'] ?? null, FILTER_VALIDATE_INT);
        if ($mapId !== false && $mapId !== null && $mapId >= 0) {
            $stmt = $pdo->prepare('SELECT * FROM map_template WHERE id=?');
            $stmt->execute([$mapId]);
            $mapDetail = $stmt->fetch() ?: null;
            if ($mapDetail) {
                $mobTemplates = $pdo->query('SELECT id,NAME FROM mob_template ORDER BY id')->fetchAll(PDO::FETCH_KEY_PAIR);
                $npcTemplates = $pdo->query('SELECT id,NAME FROM npc_template ORDER BY id')->fetchAll(PDO::FETCH_KEY_PAIR);
            }
        }
    }
    $rankingRows = [];
    $raceRewardRows = [];
    $raceRewardBounds = listBounds(0, 1, 25);
    $rankingTop = null;
    if ($tab === 'rankings') {
        $rankingTopId = filter_var($_GET['top_id'] ?? null, FILTER_VALIDATE_INT);
        if ($rankingTopId !== false && $rankingTopId !== null && $rankingTopId > 0) {
            $stmt = $pdo->prepare('SELECT id,name,top_key,finalized_at FROM chi_chi_top WHERE id=?');
            $stmt->execute([$rankingTopId]);
            $rankingTop = $stmt->fetch() ?: null;
            if ($rankingTop) {
                $rankTable = $rankingTop['finalized_at'] ? 'chi_chi_top_result' : 'chi_chi_top_score';
                $rankOrder = $rankingTop['finalized_at'] ? 'r.rank_pos ASC' : 'r.score DESC, r.player_id ASC';
                $stmt = $pdo->prepare('SELECT r.player_id,r.score,p.name,a.username '
                    . 'FROM ' . $rankTable . ' r JOIN player p ON p.id=r.player_id '
                    . 'JOIN account a ON a.id=p.account_id WHERE r.top_id=? '
                    . 'AND a.is_admin=0 AND a.admin=0 AND a.ban=0 ORDER BY ' . $rankOrder . ' LIMIT 100');
                $stmt->execute([$rankingTopId]);
                $rankingRows = $stmt->fetchAll();
            }
        }
        [$raceRewardRows,$raceRewardBounds] = fetchPaged($pdo, 'SELECT COUNT(*) FROM top_race_rewards',
            'SELECT r.id,r.player_id,p.name,r.race_type,r.rank_pos,r.item_id,r.quantity,r.claimed,r.created_at,i.NAME AS item_name,i.icon_id AS item_icon_id '
                . 'FROM top_race_rewards r LEFT JOIN player p ON p.id=r.player_id LEFT JOIN item_template i ON i.id=r.item_id ORDER BY r.id ' . $listDirection,
            [], listPage($_GET), 25);
    }
    $summary = $tab === 'dashboard' ? [
        'accounts' => (int) $pdo->query('SELECT COUNT(*) FROM account')->fetchColumn(),
        'players' => (int) $pdo->query('SELECT COUNT(*) FROM player')->fetchColumn(),
        'pending_rewards' => (int) $pdo->query('SELECT COUNT(*) FROM top_race_rewards WHERE claimed=0')->fetchColumn(),
    ] : [];
    $logs = [];
    $auditBounds = listBounds(0, 1, 25);
    if ($tab === 'audit') {
        [$logs,$auditBounds] = fetchPaged($pdo, 'SELECT COUNT(*) FROM panel_audit_log',
            'SELECT * FROM panel_audit_log ORDER BY id ' . $listDirection,
            [], listPage($_GET), 25);
    }
} catch (InvalidArgumentException | JsonException $e) {
    if (isset($pdo) && $pdo->inTransaction()) $pdo->rollBack();
    $error = $e->getMessage();
} catch (Throwable $e) {
    if (isset($pdo) && $pdo->inTransaction()) $pdo->rollBack();
    error_log('NRO panel: ' . $e->getMessage());
    $error = 'Không xử lý được yêu cầu. Kiểm tra cấu hình, bảng SQL và log PHP.';
}
if ($_SERVER['REQUEST_METHOD'] === 'POST' && $error !== null) {
    $_SESSION['flash_error'] = $error;
    header('Location: ?' . http_build_query(['tab'=>$tab] + $_GET), true, 303);
    exit;
}
if ($tab === 'shops' && !isset($shopPage)) {
    $shopPage = loadShopAdminPage($pdo, []);
}
$error = $error ?? ($_SESSION['flash_error'] ?? null);
unset($_SESSION['flash_error']);
$flash = $_SESSION['flash'] ?? null;
unset($_SESSION['flash']);
function inputDate(?string $value): string { return $value ? h(str_replace(' ', 'T', substr($value, 0, 16))) : ''; }
$serverConnected = isset($maintenance['heartbeat_at']) && $maintenance['heartbeat_at'] !== null
    && strtotime($maintenance['heartbeat_at']) >= time() - 15;
?><!doctype html><html lang="vi"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>NRO Control</title><link rel="stylesheet" href="style.css?v=2"><link rel="stylesheet" href="theme.css?v=8"></head><body>
<div class="app-shell"><aside class="sidebar"><div class="brand"><div class="brand-mark">N</div><div><strong>NRO Control</strong><span>SERVER ADMIN</span></div></div><div class="side-group"><p class="side-label">ĐIỀU KHIỂN</p><nav class="side-nav"><a class="<?= $tab === 'dashboard' ? 'active' : '' ?>" href="?tab=dashboard"><span class="nav-icon">◫</span>Tổng quan</a><a class="<?= $tab === 'maintenance' ? 'active' : '' ?>" href="?tab=maintenance"><span class="nav-icon">◉</span>Bảo trì server</a><a class="<?= $tab === 'rates' ? 'active' : '' ?>" href="?tab=rates"><span class="nav-icon">↗</span>Rate server</a></nav></div><div class="side-group"><p class="side-label">SỰ KIỆN & TOP</p><nav class="side-nav"><a class="<?= $tab === 'tops' ? 'active' : '' ?>" href="?tab=tops"><span class="nav-icon">✦</span>Top Chi Chi</a><a class="<?= $tab === 'race' ? 'active' : '' ?>" href="?tab=race"><span class="nav-icon">▤</span>Đua Top</a><a class="<?= $tab === 'rankings' ? 'active' : '' ?>" href="?tab=rankings"><span class="nav-icon">▥</span>Điểm &amp; quà top</a></nav></div><div class="side-group"><p class="side-label">DỮ LIỆU GAME</p><nav class="side-nav"><a class="<?= $tab === 'accounts' ? 'active' : '' ?>" href="?tab=accounts"><span class="nav-icon">♙</span>Account</a><a class="<?= $tab === 'players' ? 'active' : '' ?>" href="?tab=players"><span class="nav-icon">♧</span>Nhân vật</a><a class="<?= $tab === 'finance' ? 'active' : '' ?>" href="?tab=finance"><span class="nav-icon">▦</span>Giao dịch nạp</a><a class="<?= $tab === 'notices' ? 'active' : '' ?>" href="?tab=notices"><span class="nav-icon">▣</span>Thông báo</a><a class="<?= $tab === 'shops' ? 'active' : '' ?>" href="?tab=shops"><span class="nav-icon">▤</span>Shop &amp; món bán</a><a class="<?= $tab === 'items' ? 'active' : '' ?>" href="?tab=items"><span class="nav-icon">◇</span>Danh mục vật phẩm</a><a class="<?= $tab === 'maps' ? 'active' : '' ?>" href="?tab=maps"><span class="nav-icon">◈</span>Quản lý map</a></nav></div><div class="side-group"><p class="side-label">HỆ THỐNG</p><nav class="side-nav"><a class="<?= $tab === 'audit' ? 'active' : '' ?>" href="?tab=audit"><span class="nav-icon">≡</span>Nhật ký thay đổi</a></nav></div><div class="sidebar-footer"><span class="status-dot <?= $serverConnected ? 'online' : 'offline' ?>"></span><?= $serverConnected ? 'Server Java đã kết nối' : 'Chưa thấy server Java' ?></div></aside>
<div class="main-area"><header class="topbar"><div class="topbar-title"><span class="crumb">NRO Control</span><span class="crumb-sep">/</span><strong><?= h(['dashboard'=>'Tổng quan','maintenance'=>'Bảo trì server','rates'=>'Rate server','tops'=>'Top Chi Chi','race'=>'Đua Top','rankings'=>'Điểm & quà top','accounts'=>'Quản lý account','players'=>'Nhân vật','finance'=>'Giao dịch nạp','notices'=>'Thông báo','shops'=>'Shop & món bán','items'=>'Vật phẩm','maps'=>'Quản lý map','audit'=>'Nhật ký'][$tab]) ?></strong></div><div class="top-actions"><span class="admin-chip">● <?= h($_SESSION['user']) ?></span><form method="post"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><button class="text-button" name="action" value="logout">Đăng xuất</button></form></div></header>
<main class="content"><?php if ($error): ?><p class="alert error"><?= h($error) ?></p><?php endif; ?><?php if ($flash): ?><p class="alert success"><?= h($flash) ?></p><?php endif; ?>
<?php if ($tab === 'dashboard'): ?>
<div class="page-heading"><div><p class="eyebrow">TRUNG TÂM ĐIỀU KHIỂN</p><h1>Tổng quan server</h1><p>Theo dõi nhanh trạng thái game và các cấu hình đang hoạt động.</p></div><a class="button secondary" href="?tab=maintenance">Quản lý bảo trì <span>→</span></a></div>
<div class="hero-status <?= !empty($maintenance['enabled']) ? 'maintenance-on' : '' ?>"><div class="hero-orb"><span>◉</span></div><div><p class="eyebrow">TRẠNG THÁI MÁY CHỦ</p><h2><?= !$serverConnected ? 'Chưa kết nối server Java' : (!empty($maintenance['enabled']) ? 'Đang bảo trì' : 'Đang hoạt động') ?></h2><p><?= !$serverConnected ? 'Panel đang chờ bản Java có kết nối DB. Các thay đổi vẫn được lưu.' : (!empty($maintenance['enabled']) ? 'Đăng nhập đã bị khóa theo yêu cầu bảo trì.' : 'Server đang nhận người chơi đăng nhập bình thường.') ?></p></div><span class="pill <?= !$serverConnected ? 'pill-muted' : (!empty($maintenance['enabled']) ? 'pill-warning' : 'pill-success') ?>"><?= !$serverConnected ? 'CHƯA KẾT NỐI' : (!empty($maintenance['enabled']) ? 'BẢO TRÌ' : 'ONLINE') ?></span></div>
<div class="stats"><div class="stat-card"><span>Tài khoản</span><strong><?= h($summary['accounts'] ?? '—') ?></strong><small>Tổng số trong cơ sở dữ liệu</small></div><div class="stat-card"><span>Nhân vật</span><strong><?= h($summary['players'] ?? '—') ?></strong><small>Đã tạo trên server</small></div><div class="stat-card"><span>Người chơi online</span><strong><?= $serverConnected ? h($maintenance['online_count']) : '—' ?></strong><small><?= $serverConnected ? 'Cập nhật mỗi 3 giây' : 'Chờ kết nối Java' ?></small></div><div class="stat-card"><span>Quà top chưa nhận</span><strong><?= h($summary['pending_rewards'] ?? '—') ?></strong><small>Đang chờ người chơi nhận</small></div></div>
<div class="dashboard-grid"><section class="card"><div class="card-heading"><div><p class="eyebrow">CẤU HÌNH</p><h2>Rate hiện tại</h2></div><a href="?tab=rates">Chỉnh sửa →</a></div><div class="rate-list"><div><span>EXP nền</span><strong>x<?= h($rates['exp_fixed'] ?? '—') ?></strong></div><div><span>EXP theo đợt</span><strong>x<?= h($rates['exp_bonus'] ?? '—') ?></strong></div><div><span>Rate chung</span><strong>x<?= h($rates['all_rate'] ?? '—') ?></strong></div><div><span>Rơi vật phẩm</span><strong>x<?= h($rates['drop_rate'] ?? '—') ?></strong></div><div><span>Rơi vàng</span><strong>x<?= h($rates['gold_rate'] ?? '—') ?></strong></div></div></section><section class="card"><div class="card-heading"><div><p class="eyebrow">SỰ KIỆN</p><h2>Lịch và bảng top</h2></div><a href="?tab=race">Xem lịch →</a></div><div class="info-row"><span>Bắt đầu Đua Top</span><strong><?= h($race['start_at'] ?? '—') ?></strong></div><div class="info-row"><span>Kết thúc Đua Top</span><strong><?= h($race['end_at'] ?? '—') ?></strong></div><div class="info-row"><span>Top Chi Chi</span><strong><?= h(count($tops ?? [])) ?> bảng</strong></div></section></div>
<?php elseif ($tab === 'maintenance'): ?>
<div class="page-heading"><div><p class="eyebrow">ĐIỀU KHIỂN TRỰC TIẾP</p><h1>Bảo trì server</h1><p>Đóng và mở đăng nhập từ xa mà không tắt tiến trình game.</p></div></div>
<section class="card maintenance-card"><div class="card-heading"><div><p class="eyebrow">TRẠNG THÁI HIỆN TẠI</p><h2><?= !empty($maintenance['enabled']) ? 'Đang yêu cầu bảo trì' : 'Đang mở đăng nhập' ?></h2></div><span class="pill <?= !empty($maintenance['enabled']) ? 'pill-warning' : 'pill-success' ?>"><?= !empty($maintenance['enabled']) ? 'ĐANG BẬT' : 'ĐANG TẮT' ?></span></div><div class="status-details"><div><span>Kết nối Java</span><strong><?= $serverConnected ? 'Đã kết nối' : 'Chưa kết nối / bản cũ' ?></strong></div><div><span>Người chơi online</span><strong><?= $serverConnected ? h($maintenance['online_count']) : '—' ?></strong></div><div><span>Lần kết nối gần nhất</span><strong><?= h($maintenance['heartbeat_at'] ?? 'Chưa có') ?></strong></div></div><p class="hint">Bật bảo trì sẽ chặn đăng nhập mới và đăng xuất người chơi đang online sau khi server Java nhận lệnh (khoảng 3 giây). Tắt bảo trì sẽ mở đăng nhập trở lại. Lệnh bảo trì cũ từ console vẫn là lệnh đóng và khởi động lại tiến trình.</p><form method="post" action="?tab=maintenance" class="maintenance-form"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="maintenance"><input type="hidden" name="enabled" value="<?= !empty($maintenance['enabled']) ? '0' : '1' ?>"><label>Thông báo tới người chơi<input name="notice" maxlength="180" value="<?= h($maintenance['notice'] ?? 'Máy chủ đang bảo trì, vui lòng quay lại sau.') ?>" required></label><?php if (empty($maintenance['enabled'])): ?><label class="check-line"><input type="checkbox" name="confirm" value="1" required><span>Tôi xác nhận sẽ đăng xuất người chơi đang online để bảo trì.</span></label><?php endif; ?><button class="<?= !empty($maintenance['enabled']) ? 'primary' : 'danger' ?>"><?= !empty($maintenance['enabled']) ? 'Tắt bảo trì · Mở đăng nhập' : 'Bật bảo trì · Khóa đăng nhập' ?></button></form></section>
<?php elseif ($tab === 'rates' && isset($rates) && $rates): ?>
<div class="page-heading"><div><p class="eyebrow">TỐC ĐỘ PHÁT TRIỂN</p><h1>Rate server</h1><p>Điều chỉnh tỉ lệ EXP, vật phẩm và vàng từ xa.</p></div></div><section class="card"><div class="card-heading"><div><h2>Cấu hình rate</h2><p>EXP hiệu lực = EXP nền + EXP theo đợt + rate chung − 2.</p></div><span class="pill pill-muted">NHẬN SAU ~10 GIÂY</span></div><form method="post" action="?tab=rates" class="grid"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="rates">
<?php foreach (['exp_fixed'=>'EXP nền cố định','exp_bonus'=>'EXP theo đợt','all_rate'=>'Rate chung','drop_rate'=>'Rơi vật phẩm','gold_rate'=>'Xác suất rơi vàng'] as $key=>$label): ?><label><?= h($label) ?><input type="number" name="<?= h($key) ?>" min="1" max="<?= $key === 'exp_bonus' ? 127 : 100 ?>" value="<?= h($rates[$key]) ?>" required></label><?php endforeach; ?><div class="full"><button>Lưu rate</button></div></form><p class="muted">Rate chung tăng EXP, xác suất rơi đồ và lượng vàng mỗi lần rơi. Rate vàng chỉ tăng xác suất rơi vàng.</p></section>
<?php elseif ($tab === 'race'): ?>
<div class="page-heading"><div><p class="eyebrow">SỰ KIỆN XẾP HẠNG</p><h1>Lịch Đua Top</h1><p>Quản lý thời gian mở top, kết thúc và hạn nhận thưởng.</p></div></div><section class="card"><h2>Thời gian sự kiện</h2><p>Chỉ sửa trước khi lịch bắt đầu. Giờ nhập theo múi giờ của DB/server.</p><form method="post" action="?tab=race" class="grid"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="race"><label>Bắt đầu<input type="datetime-local" name="start_at" value="<?= inputDate($race['start_at'] ?? null) ?>" required></label><label>Kết thúc<input type="datetime-local" name="end_at" value="<?= inputDate($race['end_at'] ?? null) ?>" required></label><label>Hạn nhận quà<input type="datetime-local" name="claim_until" value="<?= inputDate($race['claim_until'] ?? null) ?>" required></label><div class="full"><button>Lưu lịch</button></div></form></section>
<?php elseif ($tab === 'tops'): ?>
<div class="page-heading"><div><p class="eyebrow">SỰ KIỆN & PHẦN THƯỞNG</p><h1>Top Chi Chi</h1><p>Tạo bảng top, quản lý lịch và phần thưởng theo hạng.</p></div></div><section class="card"><h2>Tạo top mới</h2><p>Top mới cần hoạt động trong game gọi <code>ChiChiTopService.addScore(topKey, player, amount)</code> để có điểm. Tạo lịch và quà trên panel không tự sinh điểm.</p><form method="post" action="?tab=tops" class="grid"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="top_save"><input type="hidden" name="id" value="0"><label>Top key<input name="top_key" maxlength="16" pattern="[A-Za-z0-9_]+" required></label><label>Tên top<input name="name" maxlength="100" required></label><label>Thứ tự<input type="number" name="sort_order" min="0" value="0" required></label><label class="checkbox"><input type="checkbox" name="enabled" checked> Bật top</label><label>Xem trước<input type="datetime-local" name="preview_at"></label><label>Bắt đầu<input type="datetime-local" name="start_at" required></label><label>Kết thúc<input type="datetime-local" name="end_at" required></label><label>Hạn nhận quà<input type="datetime-local" name="claim_until" required></label><div class="full"><button>Tạo top</button></div></form></section>
<?php foreach (($tops ?? []) as $top): $editable = !$top['snapshot_at'] && !$top['finalized_at'] && (!$top['start_at'] || $top['start_at'] > date('Y-m-d H:i:s')); ?>
<section class="card"><h2>#<?= h($top['id']) ?> · <?= h($top['name']) ?> <small><?= h($top['top_key']) ?></small></h2><p class="muted"><?= $editable ? 'Chưa bắt đầu · Có thể sửa' : 'Đã bắt đầu hoặc chốt điểm · Chỉ xem' ?></p>
<?php if ($editable): ?><form method="post" action="?tab=tops" class="grid"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="top_save"><input type="hidden" name="id" value="<?= h($top['id']) ?>"><label>Top key<input name="top_key" value="<?= h($top['top_key']) ?>" maxlength="16" required></label><label>Tên top<input name="name" value="<?= h($top['name']) ?>" maxlength="100" required></label><label>Thứ tự<input type="number" name="sort_order" min="0" value="<?= h($top['sort_order']) ?>" required></label><label class="checkbox"><input type="checkbox" name="enabled" <?= $top['enabled'] ? 'checked' : '' ?>> Bật top</label><label>Xem trước<input type="datetime-local" name="preview_at" value="<?= inputDate($top['preview_at']) ?>"></label><label>Bắt đầu<input type="datetime-local" name="start_at" value="<?= inputDate($top['start_at']) ?>" required></label><label>Kết thúc<input type="datetime-local" name="end_at" value="<?= inputDate($top['end_at']) ?>" required></label><label>Hạn nhận quà<input type="datetime-local" name="claim_until" value="<?= inputDate($top['claim_until']) ?>" required></label><div class="full"><button>Lưu top</button></div></form><?php else: ?><p><?= h($top['preview_at'] ?? '—') ?> → <?= h($top['start_at'] ?? '—') ?> → <?= h($top['end_at'] ?? '—') ?> → <?= h($top['claim_until'] ?? '—') ?></p><?php endif; ?>
<h3>Phần thưởng</h3><div class="table-wrap"><table><thead><tr><th>Hạng</th><th>Item</th><th>SL</th><th>Options JSON</th><th></th></tr></thead><tbody><?php foreach (($rewards ?? []) as $reward): if ((int)$reward['top_id'] !== (int)$top['id']) continue; ?><tr><td><?= h($reward['rank_from']) ?>–<?= h($reward['rank_to']) ?></td><td><div class="item-cell"><?= itemIconMarkup($reward['item_icon_id'] ?? null) ?><span>#<?= h($reward['item_id']) ?> · <?= h($reward['item_name'] ?? 'Thiếu template') ?></span></div></td><td><?= h($reward['quantity']) ?></td><td><code><?= h($reward['options_json']) ?></code></td><td><?php if ($editable): ?><form method="post" action="?tab=tops"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="reward_delete"><input type="hidden" name="top_id" value="<?= h($top['id']) ?>"><input type="hidden" name="reward_id" value="<?= h($reward['id']) ?>"><button class="danger">Xóa</button></form><?php endif; ?></td></tr><?php endforeach; ?></tbody></table></div>
<?php if ($editable): ?><form method="post" action="?tab=tops" class="grid reward-form"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="reward_add"><input type="hidden" name="top_id" value="<?= h($top['id']) ?>"><label>Từ hạng<input type="number" name="rank_from" min="1" max="100" value="1" required></label><label>Đến hạng<input type="number" name="rank_to" min="1" max="100" value="1" required></label><label>Item ID<input type="number" name="item_id" min="1" required></label><label>Số lượng<input type="number" name="quantity" min="1" value="1" required></label><label class="full">Options JSON (ví dụ [[30,0]])<input name="options_json" value="[]" required></label><div class="full"><button>Thêm quà</button></div></form><?php endif; ?></section>
<?php endforeach; ?>
<?php elseif ($tab === 'accounts'): ?>
<div class="page-heading"><div><p class="eyebrow">NGƯỜI CHƠI & TÀI KHOẢN</p><h1>Quản lý account</h1><p>Tìm tài khoản, xem nhân vật và khóa hoặc mở khóa tài khoản thường.</p></div><span class="pill pill-muted"><?= h($accountTotal) ?> KẾT QUẢ</span></div>
<section class="card"><div class="card-heading"><div><h2>Hồ sơ tài khoản</h2><p>Nhập ID tài khoản để xem và chỉnh các trường quan trọng.</p></div></div><form method="get" class="account-search"><input type="hidden" name="tab" value="accounts"><label for="detail-id">Account ID<input id="detail-id" name="id" type="number" min="1" value="<?= h($accountDetail['id'] ?? '') ?>" required></label><button type="submit">Mở hồ sơ</button></form>
<?php if (isset($_GET['id']) && !$accountDetail): ?><p class="alert error">Không tìm thấy tài khoản theo ID này.</p><?php endif; ?>
<?php if ($accountDetail): ?><div class="account-profile-head"><div><strong>#<?= h($accountDetail['id']) ?> · <?= h($accountDetail['username']) ?></strong><p>Tạo <?= h($accountDetail['create_time']) ?> · Đăng nhập cuối <?= h($accountDetail['last_time_login']) ?></p></div><span class="pill <?= (int)$accountDetail['ban'] ? 'pill-warning' : 'pill-success' ?>"><?= (int)$accountDetail['ban'] ? 'ĐÃ KHÓA' : 'ĐANG MỞ' ?></span></div>
<?php if (!(int)$accountDetail['is_admin']): ?><details class="account-action account-profile-action"><summary><?= (int)$accountDetail['ban'] ? 'Mở khóa tài khoản' : 'Khóa tài khoản' ?></summary><form method="post" action="?tab=accounts&amp;id=<?= h($accountDetail['id']) ?>"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="account_ban"><input type="hidden" name="account_id" value="<?= h($accountDetail['id']) ?>"><input type="hidden" name="return_id" value="<?= h($accountDetail['id']) ?>"><input type="hidden" name="ban" value="<?= (int)$accountDetail['ban'] ? '0' : '1' ?>"><label>Lý do<input name="reason" maxlength="200" <?= (int)$accountDetail['ban'] ? '' : 'required' ?>></label><button class="<?= (int)$accountDetail['ban'] ? 'primary' : 'danger' ?>"><?= (int)$accountDetail['ban'] ? 'Xác nhận mở khóa' : 'Xác nhận khóa' ?></button></form></details><?php endif; ?>
<p class="hint">Thay đổi số dư, vàng, thỏi vàng hoặc lượt quay yêu cầu khóa tài khoản và chờ server xác nhận đăng xuất. Mỗi thao tác cần mật khẩu admin và lý do. Lệnh đăng xuất gần nhất: <?= h($accountKick['result'] ?? ($accountKick ? 'ĐANG CHỜ' : 'CHƯA CÓ')) ?><?= $accountKick && $accountKick['processed_at'] ? ' · ' . h($accountKick['processed_at']) : '' ?>.</p>
<div class="account-field-grid"><?php foreach (['active'=>['Kích hoạt',1], 'is_admin'=>['Quyền admin',1], 'vnd'=>['Số dư VND',2147483647], 'tongnap'=>['Tổng nạp',2147483647], 'thoi_vang'=>['Thỏi vàng',2147483647], 'luotquay'=>['Lượt quay',2147483647], 'vang'=>['Vàng account',PHP_INT_MAX]] as $field=>$spec): ?><details class="account-field"><summary><?= h($spec[0]) ?> <strong><?= h($accountDetail[$field]) ?></strong></summary><form method="post" action="?tab=accounts&amp;id=<?= h($accountDetail['id']) ?>" class="account-field-form"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="account_update"><input type="hidden" name="account_id" value="<?= h($accountDetail['id']) ?>"><input type="hidden" name="field" value="<?= h($field) ?>"><input type="hidden" name="old_value" value="<?= h($accountDetail[$field]) ?>"><label><?= h($spec[0]) ?> · hiện tại <?= h($accountDetail[$field]) ?><input type="number" name="value" min="0" max="<?= h($spec[1]) ?>" value="<?= h($accountDetail[$field]) ?>" required></label><label>Lý do<input name="reason" maxlength="200" required></label><label>Mật khẩu admin<input name="admin_password" type="password" autocomplete="current-password" required></label><button type="submit" <?= $field !== 'active' && $field !== 'is_admin' && (int)$accountDetail['ban'] !== 1 ? 'disabled title="Khóa tài khoản trước"' : '' ?>>Lưu <?= h($spec[0]) ?></button></form></details><?php endforeach; ?></div>
<?php endif; ?></section>
<section class="card"><form method="get" class="account-search"><input type="hidden" name="tab" value="accounts"><label for="account-q">ID hoặc tên đăng nhập<input id="account-q" name="q" value="<?= h($accountSearch) ?>" maxlength="50" placeholder="Nhập ID hoặc username"></label><button type="submit">Tìm kiếm</button><?php if ($accountSearch !== ''): ?><a class="button secondary" href="?tab=accounts">Xóa lọc</a><?php endif; ?></form><p class="muted">Tài khoản admin được bảo vệ. Khóa tài khoản đang online sẽ đăng xuất người chơi sau khi server nhận lệnh.</p>
<?= listSortLinks('accounts', $listSort, ['q'=>$accountSearch]) ?>
<div class="table-wrap"><table class="account-table"><thead><tr><th>ID</th><th>Tài khoản</th><th>Nhân vật</th><th>Trạng thái</th><th>Đăng nhập gần nhất</th><th>Thao tác</th></tr></thead><tbody>
<?php foreach ($accountRows as $account): $isAdmin = (int) $account['is_admin'] === 1; $isBanned = (int) $account['ban'] === 1; ?>
<tr><td>#<?= h($account['id']) ?></td><td><strong><a class="account-link" href="?tab=accounts&amp;id=<?= h($account['id']) ?>"><?= h($account['username']) ?></a></strong><small>Tạo <?= h($account['create_time'] ?? '—') ?></small></td><td><?= h($account['character_name'] ?? 'Chưa tạo') ?></td><td><?php if ($isAdmin): ?><span class="pill pill-muted">ADMIN</span><?php elseif ($isBanned): ?><span class="pill pill-warning">ĐÃ KHÓA</span><?php elseif (!(int) $account['active']): ?><span class="pill pill-muted">CHƯA KÍCH HOẠT</span><?php else: ?><span class="pill pill-success">HOẠT ĐỘNG</span><?php endif; ?></td><td><?= h($account['last_time_login'] ?? '—') ?></td><td><?php if ($isAdmin): ?><span class="muted">Được bảo vệ</span><?php else: ?><details class="account-action"><summary><?= $isBanned ? 'Mở khóa' : 'Khóa tài khoản' ?></summary><form method="post" action="?tab=accounts"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="account_ban"><input type="hidden" name="account_id" value="<?= h($account['id']) ?>"><input type="hidden" name="ban" value="<?= $isBanned ? '0' : '1' ?>"><input type="hidden" name="return_q" value="<?= h($accountSearch) ?>"><input type="hidden" name="return_page" value="<?= h($accountPage) ?>"><label>Lý do<?= $isBanned ? ' (nếu có)' : '' ?><input name="reason" maxlength="200" <?= $isBanned ? '' : 'required' ?> placeholder="<?= $isBanned ? 'Lý do mở khóa' : 'Lý do khóa tài khoản' ?>"></label><button class="<?= $isBanned ? 'primary' : 'danger' ?>" type="submit"><?= $isBanned ? 'Xác nhận mở khóa' : 'Xác nhận khóa' ?></button></form></details><?php endif; ?></td></tr>
<?php endforeach; ?>
<?php if (!$accountRows): ?><tr><td colspan="6" class="account-empty">Không tìm thấy tài khoản phù hợp.</td></tr><?php endif; ?>
</tbody></table></div>
<?= listControls('accounts', listBounds($accountTotal,$accountPage,25), ['q'=>$accountSearch,'sort'=>$listSort]) ?>
</section>
<?php elseif ($tab === 'players'): ?><div class="page-heading"><div><p class="eyebrow">DỮ LIỆU NGƯỜI CHƠI</p><h1>Nhân vật</h1><p>Tìm nhân vật và mở tài khoản liên kết.</p></div></div><section class="card"><form method="get" class="account-search"><input type="hidden" name="tab" value="players"><label for="player-q">ID, tên nhân vật hoặc account<input id="player-q" name="q" value="<?= h($playerSearch ?? '') ?>" maxlength="50" placeholder="Tìm nhân vật"></label><button>Tìm kiếm</button></form><?= listSortLinks('players', $listSort, ['q'=>$playerSearch]) ?><div class="table-wrap"><table><thead><tr><th>ID</th><th>Nhân vật</th><th>Hành tinh</th><th>Account</th><th>Trạng thái</th><th>Tạo lúc</th></tr></thead><tbody><?php foreach ($playerRows as $player): ?><tr><td>#<?= h($player['id']) ?></td><td><strong><?= h($player['name']) ?></strong></td><td><?= h([0=>'Trái Đất',1=>'Namek',2=>'Xayda'][(int)$player['gender']] ?? $player['gender']) ?></td><td><?php if ($player['account_id']): ?><a class="account-link" href="?tab=accounts&amp;id=<?= h($player['account_id']) ?>"><?= h($player['username'] ?? '#' . $player['account_id']) ?></a><?php else: ?>—<?php endif; ?></td><td><?= (int)$player['ban'] ? 'Đã khóa' : ((int)$player['active'] ? 'Hoạt động' : 'Chưa kích hoạt') ?></td><td><?= h($player['create_time']) ?></td></tr><?php endforeach; ?><?php if (!$playerRows): ?><tr><td colspan="6" class="account-empty">Không có nhân vật phù hợp.</td></tr><?php endif; ?></tbody></table></div><?= listControls('players', $playerBounds, ['q'=>$playerSearch,'sort'=>$listSort]) ?><p class="muted">Dữ liệu túi đồ và chỉ số nhân vật do server Java quản lý; sửa trực tiếp khi nhân vật online có thể bị ghi đè.</p></section>
<?php elseif ($tab === 'finance'): ?><div class="page-heading"><div><p class="eyebrow">ĐỐI SOÁT</p><h1>Giao dịch nạp</h1><p>Tra cứu giao dịch ngân hàng và thẻ, đối chiếu với số dư account.</p></div></div><section class="card"><div class="account-tabs"><a class="button secondary <?= $financeType === 'bank' ? 'selected' : '' ?>" href="?tab=finance&amp;type=bank">Chuyển khoản</a><a class="button secondary <?= $financeType === 'card' ? 'selected' : '' ?>" href="?tab=finance&amp;type=card">Nạp thẻ</a></div><form method="get" class="account-search"><input type="hidden" name="tab" value="finance"><input type="hidden" name="type" value="<?= h($financeType) ?>"><label for="finance-q">Account hoặc mã giao dịch<input id="finance-q" name="q" value="<?= h($financeSearch) ?>" maxlength="50" placeholder="Tìm giao dịch"></label><button>Tìm kiếm</button></form><?= listSortLinks('finance', $listSort, ['type'=>$financeType,'q'=>$financeSearch]) ?><div class="table-wrap"><table><thead><tr><th>ID</th><th>Mã giao dịch</th><th>Account</th><th>Số tiền</th><th>Trạng thái</th><th>Đã cộng</th><th>Thời gian</th></tr></thead><tbody><?php foreach ($financeRows as $payment): ?><tr><td>#<?= h($payment['id']) ?></td><td><code><?= h($payment['reference']) ?></code></td><td><?= h($payment['username']) ?></td><td><?= h($payment['amount']) ?></td><td><?= h($payment['status']) ?></td><td><span class="pill <?= (int)$payment['is_credited'] ? 'pill-success' : 'pill-warning' ?>"><?= (int)$payment['is_credited'] ? 'ĐÃ CỘNG' : 'CHƯA CỘNG' ?></span></td><td><?= h($payment['happened_at']) ?></td></tr><?php endforeach; ?><?php if (!$financeRows): ?><tr><td colspan="7" class="account-empty">Không có giao dịch phù hợp.</td></tr><?php endif; ?></tbody></table></div><?= listControls('finance', $financeBounds, ['type'=>$financeType,'q'=>$financeSearch,'sort'=>$listSort]) ?><p class="muted">Trạng thái cộng tiền do hệ thống thanh toán xử lý; panel chỉ hiển thị để tránh cộng trùng.</p></section>
<?php elseif ($tab === 'rankings'): ?><div class="page-heading"><div><p class="eyebrow">THEO DÕI SỰ KIỆN</p><h1>Điểm &amp; quà top</h1><p>Xem thứ hạng Top Chi Chi và quà Đua Top đã phát hoặc đã nhận.</p></div></div><section class="card"><h2>Điểm Top Chi Chi</h2><form method="get" class="account-search"><input type="hidden" name="tab" value="rankings"><label for="ranking-top">Top ID<select id="ranking-top" name="top_id" required><option value="">Chọn bảng top</option><?php foreach ($tops as $top): ?><option value="<?= h($top['id']) ?>" <?= $rankingTop && (int)$rankingTop['id'] === (int)$top['id'] ? 'selected' : '' ?>>#<?= h($top['id']) ?> · <?= h($top['name']) ?></option><?php endforeach; ?></select></label><button>Xem top</button></form><?php if ($rankingTop): ?><p class="muted"><?= $rankingTop['finalized_at'] ? 'Kết quả đã chốt' : 'Điểm hiện tại, chưa chốt' ?> · <?= h($rankingTop['top_key']) ?></p><div class="table-wrap"><table><thead><tr><th>Hạng</th><th>Nhân vật</th><th>Account</th><th>Điểm</th></tr></thead><tbody><?php foreach ($rankingRows as $i=>$rank): ?><tr><td>#<?= h($i+1) ?></td><td><?= h($rank['name'] ?? '#' . $rank['player_id']) ?></td><td><?= h($rank['username'] ?? '—') ?></td><td><?= h($rank['score']) ?></td></tr><?php endforeach; ?><?php if (!$rankingRows): ?><tr><td colspan="4" class="account-empty">Chưa có điểm cho top này.</td></tr><?php endif; ?></tbody></table></div><?php elseif (isset($_GET['top_id'])): ?><p class="alert error">Không tìm thấy bảng top.</p><?php endif; ?></section><section class="card"><h2>Quà Đua Top</h2><?= listSortLinks('rankings', $listSort, ['top_id'=>$_GET['top_id'] ?? '']) ?><div class="table-wrap"><table><thead><tr><th>ID</th><th>Nhân vật</th><th>Loại top</th><th>Hạng</th><th>Vật phẩm</th><th>Trạng thái</th><th>Thời gian</th></tr></thead><tbody><?php foreach ($raceRewardRows as $reward): ?><tr><td>#<?= h($reward['id']) ?></td><td><?= h($reward['name'] ?? '#' . $reward['player_id']) ?></td><td><?= h($reward['race_type']) ?></td><td>#<?= h($reward['rank_pos']) ?></td><td><div class="item-cell"><?= itemIconMarkup($reward['item_icon_id'] ?? null) ?><span>#<?= h($reward['item_id']) ?> · <?= h($reward['item_name'] ?? 'Thiếu template') ?><small>× <?= h($reward['quantity']) ?></small></span></div></td><td><span class="pill <?= (int)$reward['claimed'] ? 'pill-success' : 'pill-warning' ?>"><?= (int)$reward['claimed'] ? 'ĐÃ NHẬN' : 'CHỜ NHẬN' ?></span></td><td><?= h($reward['created_at']) ?></td></tr><?php endforeach; ?><?php if (!$raceRewardRows): ?><tr><td colspan="7" class="account-empty">Chưa có quà Đua Top.</td></tr><?php endif; ?></tbody></table></div><?= listControls('rankings', $raceRewardBounds, ['top_id'=>$_GET['top_id'] ?? '','sort'=>$listSort]) ?></section>
<?php elseif ($tab === 'notices'): ?><div class="page-heading"><div><p class="eyebrow">NỘI DUNG TRONG GAME</p><h1>Thông báo</h1><p>Thêm, sửa hoặc xóa nội dung trong tab thông báo của trò chơi.</p></div></div><section class="card"><h2>Thêm thông báo</h2><form method="post" action="?tab=notices" class="notice-form"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="notice_save"><input type="hidden" name="notice_id" value="0"><label>Tiêu đề<input name="title" maxlength="80" required></label><label>Nội dung<textarea name="body" maxlength="2000" rows="5" required></textarea></label><button>Đăng thông báo</button></form><p class="muted">Bản Java mới đọc trực tiếp từ DB mỗi khi người chơi mở tab thông báo.</p></section><section class="card"><h2>Thông báo hiện có</h2><?= listSortLinks('notices', $listSort) ?><div class="notice-list"><?php foreach ($noticeRows as $notice): ?><details class="notice-entry"><summary><span>#<?= h($notice['id']) ?> · <?= h($notice['name']) ?></span><span class="muted">Sửa / xóa</span></summary><p><?= nl2br(h($notice['text'])) ?></p><form method="post" action="?tab=notices" class="notice-form"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="notice_save"><input type="hidden" name="notice_id" value="<?= h($notice['id']) ?>"><label>Tiêu đề<input name="title" value="<?= h($notice['name']) ?>" maxlength="80" required></label><label>Nội dung<textarea name="body" maxlength="2000" rows="5" required><?= h($notice['text']) ?></textarea></label><button>Lưu thay đổi</button></form><form method="post" action="?tab=notices" class="notice-delete"><input type="hidden" name="csrf" value="<?= h(csrf()) ?>"><input type="hidden" name="action" value="notice_delete"><input type="hidden" name="notice_id" value="<?= h($notice['id']) ?>"><label>Mật khẩu admin để xóa<input type="password" name="admin_password" autocomplete="current-password" required></label><button class="danger">Xóa thông báo</button></form></details><?php endforeach; ?><?php if (!$noticeRows): ?><p class="muted">Chưa có thông báo.</p><?php endif; ?></div><?= listControls('notices', $noticeBounds, ['sort'=>$listSort]) ?></section>
<?php elseif ($tab === 'shops'): ?><?php require dirname(__DIR__) . '/private/shop_view.php'; ?>
<?php elseif ($tab === 'items'): ?><?php require dirname(__DIR__) . '/private/item_view.php'; ?>
<?php elseif ($tab === 'maps'): ?><?php require dirname(__DIR__) . '/private/map_view.php'; ?>
<?php elseif ($tab === 'audit'): ?><div class="page-heading"><div><p class="eyebrow">LỊCH SỬ QUẢN TRỊ</p><h1>Nhật ký thay đổi</h1><p>100 thao tác gần nhất được thực hiện trên panel.</p></div></div><section class="card"><?= listSortLinks('audit', $listSort) ?><div class="table-wrap"><table><thead><tr><th>Thời gian</th><th>Admin</th><th>Hành động</th><th>Chi tiết</th><th>IP</th></tr></thead><tbody><?php foreach (($logs ?? []) as $log): ?><tr><td><?= h($log['created_at']) ?></td><td><?= h($log['actor']) ?></td><td><?= h($log['action']) ?></td><td><code><?= h($log['details']) ?></code></td><td><?= h($log['ip_address']) ?></td></tr><?php endforeach; ?></tbody></table></div><?= listControls('audit', $auditBounds, ['sort'=>$listSort]) ?></section><?php endif; ?>
</main></div></div><script src="catalog-picker.js?v=3" defer></script><script src="map-editor.js?v=1" defer></script><script src="app.js?v=7" defer></script></body></html>
