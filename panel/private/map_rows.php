<?php
declare(strict_types=1);

function mapEditorRow(string $kind, string|int $index, ?array $entry, array $templates): string {
    $isMob = $kind === 'mobs';
    $id = $entry[0] ?? array_key_first($templates);
    $prefix = $kind . '_rows[' . $index . ']';
    ob_start();
    ?>
    <div class="map-entry" data-map-entry>
        <div class="map-entry-fields">
            <label class="map-entry-name"><?= $isMob ? 'Tên quái' : 'Tên NPC' ?>
                <select name="<?= h($prefix) ?>[id]" required>
                    <?php if ($id !== null && !isset($templates[(int) $id])): ?><option value="<?= h($id) ?>" selected>#<?= h($id) ?> · Chưa có template</option><?php endif; ?>
                    <?php foreach ($templates as $templateId => $name): ?><option value="<?= h($templateId) ?>" <?= (int) $id === (int) $templateId ? 'selected' : '' ?>><?= h($name) ?> · #<?= h($templateId) ?></option><?php endforeach; ?>
                </select>
            </label>
            <?php if ($isMob): ?>
                <label>Cấp<input type="number" name="<?= h($prefix) ?>[level]" min="-128" max="127" value="<?= h($entry[1] ?? 1) ?>" required></label>
                <label>HP<input type="number" name="<?= h($prefix) ?>[hp]" min="1" max="2147483647" value="<?= h($entry[2] ?? 100) ?>" required></label>
            <?php endif; ?>
            <label>X<input type="number" name="<?= h($prefix) ?>[x]" min="-32768" max="32767" value="<?= h($entry[$isMob ? 3 : 1] ?? 0) ?>" required></label>
            <label>Y<input type="number" name="<?= h($prefix) ?>[y]" min="-32768" max="32767" value="<?= h($entry[$isMob ? 4 : 2] ?? 0) ?>" required></label>
            <?php if (!$isMob): ?><label>Tham số thêm <span class="muted">(nếu có)</span><input type="number" name="<?= h($prefix) ?>[extra]" min="0" max="2147483647" value="<?= h($entry[3] ?? '') ?>"></label><?php endif; ?>
        </div>
        <button class="map-entry-remove" type="button" data-map-remove aria-label="Xóa <?= $isMob ? 'quái' : 'NPC' ?> khỏi map">Xóa dòng</button>
    </div>
    <?php
    return (string) ob_get_clean();
}
