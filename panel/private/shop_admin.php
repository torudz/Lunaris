<?php
declare(strict_types=1);

function shopTabItemId(int $tabId): int {
    return $tabId >= 41 && $tabId <= 43 ? $tabId - 31 : $tabId;
}

function shopText(string $key, int $max): string {
    $value = trim((string) ($_POST[$key] ?? ''));
    if ($value === '' || mb_strlen($value) > $max) {
        throw new InvalidArgumentException("$key cần từ 1 đến $max ký tự.");
    }
    return $value;
}

function shopExists(PDO $pdo, string $table, int $id): bool {
    $allowed = ['npc_template', 'item_template', 'item_option_template', 'shop', 'tab_shop'];
    if (!in_array($table, $allowed, true)) throw new LogicException('Bảng không hợp lệ.');
    $stmt = $pdo->prepare("SELECT 1 FROM `$table` WHERE id=?");
    $stmt->execute([$id]);
    return (bool) $stmt->fetchColumn();
}

function handleShopAdminAction(PDO $pdo, string $action): never {
    $pdo->beginTransaction();
    switch ($action) {
        case 'shop_save':
            $id = requiredInt('id', 0, PHP_INT_MAX);
            $npc = requiredInt('npc_id', 0, 127);
            $type = requiredInt('type_shop', 0, 3);
            $tag = shopText('tag_name', 50);
            if (!in_array($type, [0, 1, 3], true) || !preg_match('/^[A-Za-z0-9_-]+$/', $tag)) {
                throw new InvalidArgumentException('Loại shop hoặc tag không hợp lệ.');
            }
            if (!shopExists($pdo, 'npc_template', $npc)) throw new InvalidArgumentException('NPC ID không tồn tại.');
            $stmt = $pdo->prepare('SELECT id FROM shop WHERE tag_name=? AND id<>? LIMIT 1');
            $stmt->execute([$tag, $id]);
            if ($stmt->fetch()) throw new InvalidArgumentException('Tag shop đã được sử dụng.');
            $before = null;
            if ($id) {
                $stmt = $pdo->prepare('SELECT * FROM shop WHERE id=? FOR UPDATE');
                $stmt->execute([$id]);
                $before = $stmt->fetch();
                if (!$before) throw new InvalidArgumentException('Không tìm thấy shop.');
                $pdo->prepare('UPDATE shop SET npc_id=?,tag_name=?,type_shop=? WHERE id=?')->execute([$npc, $tag, $type, $id]);
            } else {
                $pdo->prepare('INSERT INTO shop (npc_id,tag_name,type_shop) VALUES (?,?,?)')->execute([$npc, $tag, $type]);
                $id = (int) $pdo->lastInsertId();
            }
            audit($pdo, 'shop_save', ['id'=>$id, 'before'=>$before, 'after'=>compact('npc','tag','type')]);
            $pdo->commit();
            redirectTo('shops', 'Đã lưu shop #' . $id . '. Khởi động lại Java để áp dụng.', ['shop_id'=>$id]);
        case 'shop_tab_save':
            $id = requiredInt('id', 0, PHP_INT_MAX);
            $shopId = requiredInt('shop_id', 1, PHP_INT_MAX);
            $name = shopText('name', 50);
            if (!shopExists($pdo, 'shop', $shopId)) throw new InvalidArgumentException('Shop không tồn tại.');
            $before = null;
            if ($id) {
                $stmt = $pdo->prepare('SELECT * FROM tab_shop WHERE id=? AND shop_id=? FOR UPDATE');
                $stmt->execute([$id, $shopId]);
                $before = $stmt->fetch();
                if (!$before) throw new InvalidArgumentException('Tab shop không tồn tại.');
                $pdo->prepare('UPDATE tab_shop SET NAME=? WHERE id=?')->execute([$name, $id]);
            } else {
                $pdo->prepare('INSERT INTO tab_shop (shop_id,NAME) VALUES (?,?)')->execute([$shopId, $name]);
                $id = (int) $pdo->lastInsertId();
            }
            audit($pdo, 'shop_tab_save', ['id'=>$id, 'shop_id'=>$shopId, 'before'=>$before, 'name'=>$name]);
            $pdo->commit();
            redirectTo('shops', 'Đã lưu tab #' . $id . '. Khởi động lại Java để áp dụng.', ['shop_id'=>$shopId,'tab_id'=>$id]);
        case 'shop_item_save':
            $id = requiredInt('id', 0, PHP_INT_MAX);
            $shopId = requiredInt('shop_id', 1, PHP_INT_MAX);
            $tabId = requiredInt('tab_id', 1, PHP_INT_MAX);
            $tempId = requiredInt('temp_id', 0, 32767);
            $type = requiredInt('type_sell', 0, 4);
            $cost = requiredInt('cost', 0, 2147483647);
            $icon = requiredInt('icon_spec', 0, 32767);
            $isNew = requiredInt('is_new', 0, 1);
            $isSell = requiredInt('is_sell', 0, 1);
            if (!in_array($type, [0,1,3,4], true)) throw new InvalidArgumentException('Loại tiền không hợp lệ.');
            $tabStmt = $pdo->prepare('SELECT id FROM tab_shop WHERE id=? AND shop_id=?');
            $tabStmt->execute([$tabId, $shopId]);
            if (!$tabStmt->fetch() || !shopExists($pdo, 'item_template', $tempId)) {
                throw new InvalidArgumentException('Tab hoặc item template không tồn tại.');
            }
            $dataTabId = shopTabItemId($tabId);
            $before = null;
            if ($id) {
                $stmt = $pdo->prepare('SELECT * FROM item_shop WHERE id=? AND tab_id=? FOR UPDATE');
                $stmt->execute([$id, $dataTabId]);
                $before = $stmt->fetch();
                if (!$before) throw new InvalidArgumentException('Món bán không thuộc tab này.');
                $pdo->prepare('UPDATE item_shop SET temp_id=?,is_new=?,is_sell=?,type_sell=?,cost=?,icon_spec=? WHERE id=?')
                    ->execute([$tempId,$isNew,$isSell,$type,$cost,$icon,$id]);
            } else {
                $pdo->prepare('INSERT INTO item_shop (tab_id,temp_id,is_new,is_sell,type_sell,cost,icon_spec) VALUES (?,?,?,?,?,?,?)')
                    ->execute([$dataTabId,$tempId,$isNew,$isSell,$type,$cost,$icon]);
                $id = (int) $pdo->lastInsertId();
            }
            audit($pdo, 'shop_item_save', ['id'=>$id,'shop_id'=>$shopId,'tab_id'=>$tabId,'before'=>$before,
                'after'=>compact('tempId','isNew','isSell','type','cost','icon')]);
            $pdo->commit();
            redirectTo('shops', 'Đã lưu món bán #' . $id . '. Khởi động lại Java để áp dụng.',
                ['shop_id'=>$shopId,'tab_id'=>$tabId,'item_id'=>$id,'page'=>listPage($_POST,'return_page'),
                    'sort'=>listSort(['sort'=>$_POST['return_sort'] ?? 'asc'])]);
        case 'shop_option_save':
            $id = requiredInt('id', 0, PHP_INT_MAX);
            $shopId = requiredInt('shop_id', 1, PHP_INT_MAX);
            $tabId = requiredInt('tab_id', 1, PHP_INT_MAX);
            $itemId = requiredInt('item_id', 1, PHP_INT_MAX);
            $optionId = requiredInt('option_id', 0, PHP_INT_MAX);
            $param = requiredInt('param', -1000000000, 1000000000);
            if (!shopExists($pdo, 'item_option_template', $optionId)) throw new InvalidArgumentException('Option template không tồn tại.');
            $stmt = $pdo->prepare('SELECT i.id FROM item_shop i JOIN tab_shop t ON t.shop_id=? AND t.id=? WHERE i.id=? AND i.tab_id=?');
            $stmt->execute([$shopId,$tabId,$itemId,shopTabItemId($tabId)]);
            if (!$stmt->fetch()) throw new InvalidArgumentException('Món bán không thuộc tab này.');
            $before = null;
            if ($id) {
                $stmt = $pdo->prepare('SELECT * FROM item_shop_option WHERE id=? AND item_shop_id=? FOR UPDATE');
                $stmt->execute([$id,$itemId]);
                $before = $stmt->fetch();
                if (!$before) throw new InvalidArgumentException('Option của món bán không tồn tại.');
                $pdo->prepare('UPDATE item_shop_option SET option_id=?,param=? WHERE id=?')->execute([$optionId,$param,$id]);
            } else {
                $pdo->prepare('INSERT INTO item_shop_option (item_shop_id,option_id,param) VALUES (?,?,?)')->execute([$itemId,$optionId,$param]);
                $id = (int) $pdo->lastInsertId();
            }
            audit($pdo, 'shop_option_save', ['id'=>$id,'item_id'=>$itemId,'before'=>$before,'after'=>compact('optionId','param')]);
            $pdo->commit();
            redirectTo('shops', 'Đã lưu option #' . $id . '. Khởi động lại Java để áp dụng.',
                ['shop_id'=>$shopId,'tab_id'=>$tabId,'item_id'=>$itemId,'page'=>listPage($_POST,'return_page'),
                    'sort'=>listSort(['sort'=>$_POST['return_sort'] ?? 'asc'])]);
        case 'shop_option_delete':
            $id = requiredInt('id', 1, PHP_INT_MAX);
            $shopId = requiredInt('shop_id', 1, PHP_INT_MAX);
            $tabId = requiredInt('tab_id', 1, PHP_INT_MAX);
            $itemId = requiredInt('item_id', 1, PHP_INT_MAX);
            $stmt = $pdo->prepare('SELECT o.* FROM item_shop_option o JOIN item_shop i ON i.id=o.item_shop_id JOIN tab_shop t ON t.id=? AND t.shop_id=? WHERE o.id=? AND o.item_shop_id=? AND i.tab_id=? FOR UPDATE');
            $stmt->execute([$tabId,$shopId,$id,$itemId,shopTabItemId($tabId)]);
            $before = $stmt->fetch();
            if (!$before) throw new InvalidArgumentException('Option của món bán không tồn tại.');
            $pdo->prepare('DELETE FROM item_shop_option WHERE id=?')->execute([$id]);
            audit($pdo, 'shop_option_delete', ['id'=>$id,'item_id'=>$itemId,'before'=>$before]);
            $pdo->commit();
            redirectTo('shops', 'Đã xóa option #' . $id . '. Khởi động lại Java để áp dụng.',
                ['shop_id'=>$shopId,'tab_id'=>$tabId,'item_id'=>$itemId,'page'=>listPage($_POST,'return_page'),
                    'sort'=>listSort(['sort'=>$_POST['return_sort'] ?? 'asc'])]);
        case 'item_template_save':
            $id = requiredInt('id', 0, 32767);
            verifyAdminPassword($pdo);
            $name = shopText('name', 255);
            $description = trim((string) ($_POST['description'] ?? ''));
            if (mb_strlen($description) > 75) throw new InvalidArgumentException('Mô tả tối đa 75 ký tự.');
            $type = requiredInt('type', 0, 127);
            $gender = requiredInt('gender', 0, 3);
            $level = requiredInt('level', 0, 127);
            $icon = requiredInt('icon_id', 0, 32767);
            $part = requiredInt('part', -32768, 32767);
            $stack = requiredInt('is_up_to_up', 0, 1);
            $power = requiredInt('power_require', 0, 2147483647);
            $gold = requiredInt('gold', 0, 2147483647);
            $gem = requiredInt('gem', 0, 2147483647);
            $head = requiredInt('head', -1, 2147483647);
            $body = requiredInt('body', -1, 2147483647);
            $leg = requiredInt('leg', -1, 2147483647);
            $stmt = $pdo->prepare('SELECT * FROM item_template WHERE id=? FOR UPDATE');
            $stmt->execute([$id]);
            $before = $stmt->fetch();
            if (!$before) throw new InvalidArgumentException('Item template không tồn tại.');
            $pdo->prepare('UPDATE item_template SET `TYPE`=?,gender=?,`NAME`=?,description=?,level=?,icon_id=?,part=?,is_up_to_up=?,power_require=?,gold=?,gem=?,head=?,body=?,leg=? WHERE id=?')
                ->execute([$type,$gender,$name,$description,$level,$icon,$part,$stack,$power,$gold,$gem,$head,$body,$leg,$id]);
            audit($pdo, 'item_template_save', ['id'=>$id,'before'=>$before,'after'=>compact('type','gender','name','description','level','icon','part','stack','power','gold','gem','head','body','leg')]);
            $pdo->commit();
            redirectTo('items', 'Đã lưu item template #' . $id . '. Khởi động lại Java để áp dụng.',
                ['id'=>$id,'q'=>substr((string)($_POST['return_q'] ?? ''),0,50),
                    'page'=>listPage($_POST,'return_page'), 'sort'=>listSort(['sort'=>$_POST['return_sort'] ?? 'asc'])]);
        case 'option_template_save':
            $id = requiredInt('id', 0, 2147483647);
            $name = shopText('name', 255);
            verifyAdminPassword($pdo);
            $stmt = $pdo->prepare('SELECT * FROM item_option_template WHERE id=? FOR UPDATE');
            $stmt->execute([$id]);
            $before = $stmt->fetch();
            if ($before) {
                $pdo->prepare('UPDATE item_option_template SET `NAME`=? WHERE id=?')->execute([$name,$id]);
            } else {
                $pdo->prepare('INSERT INTO item_option_template (id,`NAME`) VALUES (?,?)')->execute([$id,$name]);
            }
            audit($pdo, 'option_template_save', ['id'=>$id,'before'=>$before,'name'=>$name]);
            $pdo->commit();
            redirectTo('shops', 'Đã lưu option template #' . $id . '. Khởi động lại Java để áp dụng.', ['option_id'=>$id]);
        default:
            throw new InvalidArgumentException('Thao tác shop không hợp lệ.');
    }
}

function loadShopAdminPage(PDO $pdo, array $query): array {
    $shops = $pdo->query('SELECT s.id,s.npc_id,s.tag_name,s.type_shop,n.NAME AS npc_name FROM shop s LEFT JOIN npc_template n ON n.id=s.npc_id ORDER BY s.id LIMIT 300')->fetchAll();
    $sort = listSort($query);
    $direction = $sort === 'desc' ? 'DESC' : 'ASC';
    $itemBounds = listBounds(0, 1, 16);
    $optionBounds = listBounds(0, 1, 20);
    $shopId = filter_var($query['shop_id'] ?? ($shops[0]['id'] ?? null), FILTER_VALIDATE_INT);
    $shop = null;
    $tabs = [];
    $tab = null;
    $items = [];
    $item = null;
    $options = [];
    if ($shopId && $shopId > 0) {
        $stmt = $pdo->prepare('SELECT * FROM shop WHERE id=?');
        $stmt->execute([$shopId]);
        $shop = $stmt->fetch() ?: null;
        if ($shop) {
            $stmt = $pdo->prepare('SELECT id,shop_id,NAME FROM tab_shop WHERE shop_id=? ORDER BY id');
            $stmt->execute([$shopId]);
            $tabs = $stmt->fetchAll();
            $tabId = filter_var($query['tab_id'] ?? ($tabs[0]['id'] ?? null), FILTER_VALIDATE_INT);
            if ($tabId && $tabId > 0) {
                foreach ($tabs as $row) {
                    if ((int)$row['id'] === (int)$tabId) { $tab = $row; break; }
                }
                if ($tab) {
                    $dataTabId = shopTabItemId((int)$tab['id']);
                    [$items,$itemBounds] = fetchPaged($pdo,
                        'SELECT COUNT(*) FROM item_shop WHERE tab_id=?',
                        'SELECT i.*,t.NAME AS item_name,t.icon_id AS item_icon_id FROM item_shop i LEFT JOIN item_template t ON t.id=i.temp_id WHERE i.tab_id=? ORDER BY i.id ' . $direction,
                        [$dataTabId], listPage($query), 16);
                    $itemId = filter_var($query['item_id'] ?? null, FILTER_VALIDATE_INT);
                    if ($itemId && $itemId > 0) {
                        $stmt = $pdo->prepare('SELECT i.*,t.NAME AS item_name,t.icon_id AS item_icon_id FROM item_shop i LEFT JOIN item_template t ON t.id=i.temp_id WHERE i.id=? AND i.tab_id=?');
                        $stmt->execute([$itemId,$dataTabId]);
                        $item = $stmt->fetch() ?: null;
                        if ($item) {
                            $stmt = $pdo->prepare('SELECT o.id,o.item_shop_id,o.option_id,o.param,t.NAME AS option_name FROM item_shop_option o LEFT JOIN item_option_template t ON t.id=o.option_id WHERE o.item_shop_id=? ORDER BY o.id');
                            $stmt->execute([$itemId]);
                            $options = $stmt->fetchAll();
                        }
                    }
                }
            }
        }
    }
    $optionId = filter_var($query['option_id'] ?? null, FILTER_VALIDATE_INT);
    $optionTemplate = null;
    if ($optionId !== false && $optionId !== null && $optionId >= 0) {
        $stmt = $pdo->prepare('SELECT id,`NAME` FROM item_option_template WHERE id=?');
        $stmt->execute([$optionId]);
        $optionTemplate = $stmt->fetch() ?: null;
    }
    $optionSearch = trim((string)($query['option_q'] ?? ''));
    if (mb_strlen($optionSearch) > 50) throw new InvalidArgumentException('Từ khóa option tối đa 50 ký tự.');
    $filter = ' FROM item_option_template WHERE `NAME` LIKE ? OR id=?';
    [$optionTemplates,$optionBounds] = fetchPaged($pdo, 'SELECT COUNT(*)' . $filter,
        'SELECT id,`NAME`' . $filter . ' ORDER BY id ' . $direction,
        ['%' . $optionSearch . '%', ctype_digit($optionSearch) ? (int)$optionSearch : -1],
        listPage($query, 'option_page'), 20);
    return compact('shops','shop','tabs','tab','items','item','options','optionTemplate','optionSearch','optionTemplates','itemBounds','optionBounds','sort');
}
