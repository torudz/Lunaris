<?php
declare(strict_types=1);

function listSort(array $query): string {
    return ($query['sort'] ?? '') === 'desc' ? 'desc' : 'asc';
}

function listPage(array $query, string $key = 'page'): int {
    $page = filter_var($query[$key] ?? 1, FILTER_VALIDATE_INT);
    return max(1, min(100000, $page === false ? 1 : (int)$page));
}

function listBounds(int $total, int $page, int $size): array {
    $pages = max(1, (int)ceil($total / $size));
    $page = min($page, $pages);
    return ['total'=>$total, 'page'=>$page, 'pages'=>$pages, 'size'=>$size, 'offset'=>($page - 1) * $size];
}

function listControls(string $tab, array $bounds, array $params = [], string $pageKey = 'page'): string {
    $total = $bounds['total'];
    $page = $bounds['page'];
    $pages = $bounds['pages'];
    $start = $total ? ($page - 1) * $bounds['size'] + 1 : 0;
    $end = min($total, $page * $bounds['size']);
    $base = ['tab'=>$tab] + $params;
    $html = '<nav class="list-controls" aria-label="Phân trang"><span>' . h($start) . '–' . h($end)
        . ' / ' . h($total) . ' · Trang ' . h($page) . '/' . h($pages) . '</span><div>';
    if ($page > 1) {
        $html .= '<a class="button secondary" href="?' . h(http_build_query($base + [$pageKey=>$page-1])) . '">← Trước</a>';
    }
    if ($page < $pages) {
        $html .= '<a class="button secondary" href="?' . h(http_build_query($base + [$pageKey=>$page+1])) . '">Sau →</a>';
    }
    return $html . '</div></nav>';
}

function listSortLinks(string $tab, string $sort, array $params = []): string {
    $base = ['tab'=>$tab] + $params;
    return '<div class="sort-links" role="group" aria-label="Thứ tự dữ liệu">'
        . '<a class="' . ($sort === 'asc' ? 'selected' : '') . '" href="?' . h(http_build_query($base + ['sort'=>'asc'])) . '">ID tăng dần</a>'
        . '<a class="' . ($sort === 'desc' ? 'selected' : '') . '" href="?' . h(http_build_query($base + ['sort'=>'desc'])) . '">ID giảm dần</a></div>';
}

function fetchPaged(PDO $pdo, string $countSql, string $listSql, array $params, int $page, int $size): array {
    $count = $pdo->prepare($countSql);
    $count->execute($params);
    $bounds = listBounds((int)$count->fetchColumn(), $page, $size);
    $stmt = $pdo->prepare($listSql . ' LIMIT ? OFFSET ?');
    $position = 1;
    foreach ($params as $param) {
        $stmt->bindValue($position++, $param, is_int($param) ? PDO::PARAM_INT : PDO::PARAM_STR);
    }
    $stmt->bindValue($position++, $size, PDO::PARAM_INT);
    $stmt->bindValue($position, $bounds['offset'], PDO::PARAM_INT);
    $stmt->execute();
    return [$stmt->fetchAll(), $bounds];
}
