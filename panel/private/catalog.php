<?php
declare(strict_types=1);

function itemIconPath(int $iconId): string {
    return dirname(__DIR__, 2) . '/data/icon/x2/' . $iconId . '.png';
}

function itemIconMarkup(mixed $iconId): string {
    if ($iconId === null || !is_numeric($iconId)) return '<span class="item-icon item-icon-missing">◇</span>';
    $id = (int) $iconId;
    if ($id < 0 || $id > 32767 || !is_file(itemIconPath($id))) {
        return '<span class="item-icon item-icon-missing">◇</span>';
    }
    return '<span class="item-icon"><img src="?asset=item_icon&amp;id=' . $id
        . '" alt="" loading="lazy" width="32" height="32"></span>';
}

function sendItemIcon(int $iconId): never {
    if ($iconId < 0 || $iconId > 32767 || !is_file(itemIconPath($iconId))) {
        http_response_code(404);
        exit;
    }
    header('Content-Type: image/png');
    header('Cache-Control: private, max-age=3600');
    header('Content-Length: ' . filesize(itemIconPath($iconId)));
    readfile(itemIconPath($iconId));
    exit;
}

function sendCatalogSearch(PDO $pdo, string $type, string $query): never {
    if (!in_array($type, ['item', 'option'], true) || mb_strlen($query) > 80) {
        http_response_code(400);
        exit;
    }
    $table = $type === 'item' ? 'item_template' : 'item_option_template';
    $columns = $type === 'item' ? 'id,NAME,icon_id' : 'id,NAME';
    $exactId = ctype_digit($query) && strlen($query) < 10 ? (int) $query : -1;
    $like = '%' . str_replace(['!', '%', '_'], ['!!', '!%', '!_'], $query) . '%';
    $stmt = $pdo->prepare('SELECT ' . $columns . ' FROM ' . $table
        . ' WHERE id=? OR NAME LIKE ? ESCAPE \'!\' ORDER BY CASE WHEN id=? THEN 0 ELSE 1 END,id LIMIT 24');
    $stmt->execute([$exactId, $like, $exactId]);
    $rows = [];
    foreach ($stmt->fetchAll() as $row) {
        $iconId = $type === 'item' ? (int) $row['icon_id'] : null;
        $rows[] = [
            'id' => (int) $row['id'],
            'name' => (string) $row['NAME'],
            'icon_id' => $iconId,
            'icon_url' => $iconId !== null && is_file(itemIconPath($iconId))
                ? '?asset=item_icon&id=' . $iconId : null,
        ];
    }
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode(['results' => $rows], JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}
