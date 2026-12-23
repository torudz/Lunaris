<?php
declare(strict_types=1);

function mapIsList(array $values): bool {
    return $values === [] || array_keys($values) === range(0, count($values) - 1);
}

function decodeMapEntries(string $raw, bool $legacyMobs = false): ?array {
    $entries = json_decode($raw, true);
    if (!is_array($entries) && $legacyMobs) {
        $entries = json_decode(str_replace('"', '', $raw), true);
    }
    if (!is_array($entries) || !mapIsList($entries)) return null;
    foreach ($entries as &$entry) {
        if (is_string($entry)) {
            $entry = json_decode($entry, true);
            if (!is_array($entry)) return null;
        }
    }
    unset($entry);
    return $entries;
}

function mapEntryCount(string $raw, bool $legacyMobs = false): int {
    return count(decodeMapEntries($raw, $legacyMobs) ?? []);
}

function validatedMapRows(string $field, array $ranges): string {
    $rows = $_POST[$field . '_rows'] ?? [];
    if (!is_array($rows) || count($rows) > 500) {
        throw new InvalidArgumentException("Danh sách $field tối đa 500 dòng.");
    }
    $isMob = $field === 'mobs';
    $columns = $isMob ? ['id', 'level', 'hp', 'x', 'y'] : ['id', 'x', 'y'];
    $entries = [];
    foreach ($rows as $row) {
        if (!is_array($row)) throw new InvalidArgumentException("Dòng $field không hợp lệ.");
        $entry = [];
        foreach ($columns as $index => $column) {
            $value = filter_var($row[$column] ?? null, FILTER_VALIDATE_INT);
            [$min, $max] = $ranges[$index];
            if ($value === false || $value === null || $value < $min || $value > $max) {
                throw new InvalidArgumentException("$field: $column phải từ $min đến $max.");
            }
            $entry[] = $value;
        }
        if (!$isMob && isset($row['extra']) && $row['extra'] !== '') {
            $value = filter_var($row['extra'], FILTER_VALIDATE_INT);
            if ($value === false || $value < 0 || $value > 2147483647) {
                throw new InvalidArgumentException('Tham số NPC phải từ 0 đến 2147483647.');
            }
            $entry[] = $value;
        }
        $entries[] = $entry;
    }
    $json = json_encode($entries, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
    if (strlen($json) > 60000) throw new InvalidArgumentException("Danh sách $field quá dài.");
    return $json;
}

function saveMapTemplate(PDO $pdo): never {
    $id = requiredInt('id', 0, 32767);
    $name = trim((string) ($_POST['name'] ?? ''));
    if ($name === '' || mb_strlen($name) > 55) {
        throw new InvalidArgumentException('Tên map cần từ 1 đến 55 ký tự.');
    }
    $values = [
        'zones' => requiredInt('zones', 1, 127),
        'max_player' => requiredInt('max_player', 1, 127),
        'type' => requiredInt('type', -128, 127),
        'planet_id' => requiredInt('planet_id', -128, 127),
        'bg_type' => requiredInt('bg_type', -128, 127),
        'tile_id' => requiredInt('tile_id', -128, 127),
        'bg_id' => requiredInt('bg_id', -128, 127),
        'is_map_double' => requiredInt('is_map_double', 0, 1),
    ];
    $mobs = validatedMapRows('mobs', [[-128,127],[-128,127],[1,2147483647],[-32768,32767],[-32768,32767]]);
    $npcs = validatedMapRows('npcs', [[-128,127],[-32768,32767],[-32768,32767]]);
    verifyAdminPassword($pdo);
    $pdo->beginTransaction();
    $stmt = $pdo->prepare('SELECT NAME,zones,max_player,type,planet_id,bg_type,tile_id,bg_id,is_map_double,mobs,npcs FROM map_template WHERE id=? FOR UPDATE');
    $stmt->execute([$id]);
    $before = $stmt->fetch();
    if (!$before) throw new InvalidArgumentException('Không tìm thấy map.');
    $pdo->prepare('UPDATE map_template SET NAME=?,zones=?,max_player=?,type=?,planet_id=?,bg_type=?,tile_id=?,bg_id=?,is_map_double=?,mobs=?,npcs=? WHERE id=?')
        ->execute([$name, ...array_values($values), $mobs, $npcs, $id]);
    audit($pdo, 'map_template_save', ['id'=>$id, 'before'=>array_diff_key($before, ['mobs'=>1,'npcs'=>1]),
        'after'=>['name'=>$name] + $values,
        'mobs_before'=>hash('sha256', (string) $before['mobs']), 'mobs_after'=>hash('sha256', $mobs),
        'npcs_before'=>hash('sha256', (string) $before['npcs']), 'npcs_after'=>hash('sha256', $npcs)]);
    $pdo->commit();
    redirectTo('maps', 'Đã lưu map #' . $id . '. Khởi động lại Java để áp dụng.', [
        'id'=>$id, 'q'=>trim((string) ($_POST['return_q'] ?? '')),
        'page'=>max(1, (int) ($_POST['return_page'] ?? 1)),
        'sort'=>($_POST['return_sort'] ?? 'asc') === 'desc' ? 'desc' : 'asc',
    ]);
}
