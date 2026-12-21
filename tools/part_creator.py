#!/usr/bin/env python3
"""Create character/pet part PNGs from a sprite sheet or a single source image.

Examples:
  python tools/part_creator.py sheet --input input.png --out out --name goku \
      --cell-width 64 --cell-height 64 --cols 8 --rows 4 --start-id 1000

  python tools/part_creator.py single --input character.png --out out --name pet \
      --regions regions.json --start-id 2000 --scale 2
"""

from __future__ import annotations

import argparse
import json
import math
import sys
from collections import Counter
from pathlib import Path
from typing import Any

from PIL import Image

try:
    import pymysql
except ImportError:
    pymysql = None


PART_NAMES = ("head", "body", "leg", "pet", "npc", "boss", "effect")


def fail(message: str) -> None:
    raise SystemExit(f"Error: {message}")


def load_image(path: Path) -> Image.Image:
    if not path.is_file():
        fail(f"input image not found: {path}")
    try:
        return Image.open(path).convert("RGBA")
    except Exception as exc:
        fail(f"cannot open image {path}: {exc}")


def normalize_box(box: list[int] | tuple[int, ...], size: tuple[int, int]) -> tuple[int, int, int, int]:
    if len(box) != 4:
        fail(f"region must contain [x, y, width, height], got: {box}")
    x, y, width, height = (int(value) for value in box)
    if width <= 0 or height <= 0:
        fail(f"region width/height must be positive: {box}")
    right, bottom = x + width, y + height
    if x < 0 or y < 0 or right > size[0] or bottom > size[1]:
        fail(f"region outside source image {size}: {box}")
    return x, y, right, bottom


def trim_alpha(image: Image.Image, padding: int) -> Image.Image:
    alpha = image.getchannel("A")
    bbox = alpha.getbbox()
    if bbox is None:
        return image
    left, top, right, bottom = bbox
    left = max(0, left - padding)
    top = max(0, top - padding)
    right = min(image.width, right + padding)
    bottom = min(image.height, bottom + padding)
    return image.crop((left, top, right, bottom))


def process_crop(source: Image.Image, box: tuple[int, int, int, int], scale: float, trim: bool, padding: int) -> Image.Image:
    image = source.crop(box)
    if trim:
        image = trim_alpha(image, padding)
    if scale <= 0:
        fail("scale must be greater than zero")
    if scale != 1:
        image = image.resize(
            (max(1, round(image.width * scale)), max(1, round(image.height * scale))),
            Image.Resampling.NEAREST,
        )
    return image


def save_parts(parts: list[dict[str, Any]], out_dir: Path, manifest_args: dict[str, Any]) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    manifest: dict[str, Any] = {"tool": "part_creator", "version": 1, **manifest_args, "parts": []}
    for part in parts:
        file_name = f"{part['id']}_{part['name']}.png"
        path = out_dir / file_name
        part["image"].save(path, "PNG", optimize=True)
        manifest["parts"].append({
            "id": part["id"],
            "name": part["name"],
            "file": file_name,
            "width": part["image"].width,
            "height": part["image"].height,
            "frame": part.get("frame"),
        })
    (out_dir / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Created {len(parts)} part(s) in {out_dir}")
    print(f"Manifest: {out_dir / 'manifest.json'}")


def make_preview(parts: list[dict[str, Any]], output: Path, columns: int = 8, gap: int = 8) -> None:
    if not parts:
        return
    columns = max(1, columns)
    rows = math.ceil(len(parts) / columns)
    cell_width = max(part["image"].width for part in parts)
    cell_height = max(part["image"].height for part in parts)
    preview = Image.new("RGBA", (columns * (cell_width + gap) + gap, rows * (cell_height + gap) + gap), (40, 40, 40, 255))
    for index, part in enumerate(parts):
        x = gap + (index % columns) * (cell_width + gap)
        y = gap + (index // columns) * (cell_height + gap)
        image = part["image"]
        preview.alpha_composite(image, (x + (cell_width - image.width) // 2, y + (cell_height - image.height) // 2))
    output.parent.mkdir(parents=True, exist_ok=True)
    preview.save(output, "PNG", optimize=True)
    print(f"Preview: {output}")


def parse_region_config(path: Path) -> dict[str, list[int]]:
    if not path.is_file():
        fail(f"regions config not found: {path}")
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except Exception as exc:
        fail(f"invalid regions JSON: {exc}")
    regions = data.get("regions", data)
    if not isinstance(regions, dict):
        fail("regions JSON must be an object or contain a 'regions' object")
    result: dict[str, list[int]] = {}
    for name, box in regions.items():
        if name not in PART_NAMES:
            fail(f"unsupported part name '{name}', use one of: {', '.join(PART_NAMES)}")
        if not isinstance(box, list):
            fail(f"region '{name}' must be [x, y, width, height]")
        result[name] = box
    return result


def parse_properties(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    return values


def image_dimensions(asset_root: Path) -> dict[str, Any]:
    groups: dict[str, list[dict[str, Any]]] = {}
    for image_path in asset_root.rglob("*.png"):
        try:
            with Image.open(image_path) as image:
                relative = image_path.relative_to(asset_root)
                group = relative.parts[0] if relative.parts else "root"
                groups.setdefault(group, []).append({
                    "file": str(relative),
                    "width": image.width,
                    "height": image.height,
                })
        except Exception:
            continue
    summary: dict[str, Any] = {}
    for group, images in groups.items():
        sizes = Counter((item["width"], item["height"]) for item in images)
        non_trivial = [item for item in images if item["width"] > 1 and item["height"] > 1]
        non_trivial_sizes = Counter((item["width"], item["height"]) for item in non_trivial)
        summary[group] = {
            "count": len(images),
            "non_trivial_count": len(non_trivial),
            "common_sizes": [
                {"width": width, "height": height, "ratio": round(width / height, 4), "count": count}
                for (width, height), count in sizes.most_common(12)
            ],
            "common_non_trivial_sizes": [
                {"width": width, "height": height, "ratio": round(width / height, 4), "count": count}
                for (width, height), count in non_trivial_sizes.most_common(12)
            ],
            "samples": images[:12],
        }
    return summary


def run_db_report(args: argparse.Namespace) -> None:
    if pymysql is None:
        fail("DB report cần PyMySQL. Cài bằng: python -m pip install pymysql")
    config = parse_properties(Path(args.config))
    connection = pymysql.connect(
        host=args.host or config.get("database.host", "localhost"),
        port=int(args.port or config.get("database.port", "3306")),
        user=args.user or config.get("database.user", "root"),
        password=config.get("database.pass", ""),
        database=args.database or config.get("database.name", "nro"),
        charset="utf8mb4",
        cursorclass=pymysql.cursors.DictCursor,
    )
    try:
        with connection.cursor() as cursor:
            cursor.execute("SELECT id, TYPE AS type, DATA AS data FROM part ORDER BY id LIMIT %s", (args.limit,))
            parts = cursor.fetchall()
            cursor.execute("SELECT id, name, gender, part, head, body, leg FROM item_template WHERE part >= 0 OR head >= 0 OR body >= 0 OR leg >= 0 ORDER BY id LIMIT %s", (args.limit,))
            items = cursor.fetchall()
            cursor.execute("SELECT id, name, head, body, leg, avatar FROM npc_template ORDER BY id LIMIT %s", (args.limit,))
            npcs = cursor.fetchall()
            cursor.execute("SELECT id, name, gender, head FROM player ORDER BY id DESC LIMIT %s", (args.limit,))
            players = cursor.fetchall()
    finally:
        connection.close()

    report = {
        "database": args.database or config.get("database.name", "nro"),
        "part_samples": parts,
        "item_template_samples": items,
        "npc_template_samples": npcs,
        "player_samples": players,
        "asset_dimensions": image_dimensions(Path(args.asset_root)),
        "notes": {
            "part_data_format": "DATA is a JSON array of [imageId, offsetX, offsetY] frames",
            "item_mapping": "item_template maps item to part/head/body/leg",
            "npc_mapping": "npc_template maps NPC directly to head/body/leg",
        },
    }
    output = Path(args.out)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2, default=str), encoding="utf-8")
    print(f"DB report: {output}")
    print(f"part samples={len(parts)}, item samples={len(items)}, npc samples={len(npcs)}, player samples={len(players)}")
    for group, info in report["asset_dimensions"].items():
        common = info["common_non_trivial_sizes"][0] if info["common_non_trivial_sizes"] else None
        print(f"assets/{group}: count={info['count']}, common_non_trivial_size={common}")
def parse_ints(value: str) -> list[int]:
    try:
        return [int(item.strip()) for item in value.split(",") if item.strip()]
    except ValueError as exc:
        fail(f"invalid integer list '{value}': {exc}")


def sql_quote(value: str) -> str:
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def run_template_part(args: argparse.Namespace) -> None:
    if pymysql is None:
        fail("template-part cần PyMySQL. Cài bằng: python -m pip install pymysql")
    config = parse_properties(Path(args.config))
    connection = pymysql.connect(
        host=args.host or config.get("database.host", "localhost"),
        port=int(args.port or config.get("database.port", "3306")),
        user=args.user or config.get("database.user", "root"),
        password=config.get("database.pass", ""),
        database=args.database or config.get("database.name", "nro"),
        charset="utf8mb4",
        cursorclass=pymysql.cursors.DictCursor,
    )
    try:
        with connection.cursor() as cursor:
            template_ids = [args.template_head, args.template_body, args.template_leg]
            placeholders = ",".join(["%s"] * len(template_ids))
            cursor.execute(f"SELECT id, TYPE AS type, DATA AS data FROM part WHERE id IN ({placeholders})", template_ids)
            rows = {int(row["id"]): row for row in cursor.fetchall()}
    finally:
        connection.close()

    frame_map = {
        "head": parse_ints(args.head_images),
        "body": parse_ints(args.body_images),
        "leg": parse_ints(args.leg_images),
    }
    template_map = {
        "head": (args.template_head, args.new_head),
        "body": (args.template_body, args.new_body),
        "leg": (args.template_leg, args.new_leg),
    }
    output_parts: list[dict[str, Any]] = []
    sql_lines = ["START TRANSACTION;"]
    for name, (template_id, new_id) in template_map.items():
        row = rows.get(template_id)
        if row is None:
            fail(f"template part {template_id} not found in DB")
        try:
            frames = json.loads(row["data"])
        except Exception as exc:
            fail(f"invalid DATA for part {template_id}: {exc}")
        images = frame_map[name]
        if len(images) != len(frames):
            fail(f"{name}: template has {len(frames)} frames but received {len(images)} image IDs")
        new_frames = [[image_id, frame[1], frame[2]] for image_id, frame in zip(images, frames)]
        data = json.dumps(new_frames, ensure_ascii=False, separators=(",", ":"))
        output_parts.append({"id": new_id, "type": int(row["type"]), "name": name, "template_id": template_id, "data": new_frames})
        sql_lines.append(f"INSERT INTO part (id, TYPE, DATA) VALUES ({new_id}, {int(row['type'])}, {sql_quote(data)}) ON DUPLICATE KEY UPDATE TYPE=VALUES(TYPE), DATA=VALUES(DATA);")

    array_row: dict[str, Any] | None = None
    if args.array_head_id is not None:
        if not args.array_head_frames:
            fail("--array-head-frames is required with --array-head-id")
        array_frames = parse_ints(args.array_head_frames)
        array_data = json.dumps(array_frames, separators=(",", ":"))
        array_row = {"id": args.array_head_id, "data": array_frames}
        sql_lines.append(f"INSERT INTO array_head_2_frames (id, data) VALUES ({args.array_head_id}, {sql_quote(array_data)}) ON DUPLICATE KEY UPDATE data=VALUES(data);")
    sql_lines.append("COMMIT;")

    report = {"database": args.database or config.get("database.name", "nro"), "parts": output_parts, "array_head_2_frames": array_row}
    output = Path(args.out)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    sql_output = output.with_suffix(".sql")
    sql_output.write_text("\n".join(sql_lines) + "\n", encoding="utf-8")

    if args.write_db:
        connection = pymysql.connect(
            host=args.host or config.get("database.host", "localhost"),
            port=int(args.port or config.get("database.port", "3306")),
            user=args.user or config.get("database.user", "root"),
            password=config.get("database.pass", ""),
            database=args.database or config.get("database.name", "nro"),
            charset="utf8mb4",
        )
        try:
            with connection.cursor() as cursor:
                for statement in sql_lines[1:-1]:
                    cursor.execute(statement)
            connection.commit()
        finally:
            connection.close()
        print("Database updated")
    print(f"Part output: {output}")
    print(f"SQL output: {sql_output}")



def run_sheet(args: argparse.Namespace) -> None:
    source = load_image(Path(args.input))
    if args.cell_width <= 0 or args.cell_height <= 0:
        fail("cell width and height must be positive")
    cols = args.cols or source.width // args.cell_width
    rows = args.rows or source.height // args.cell_height
    if cols <= 0 or rows <= 0:
        fail("sheet has no complete cells")
    if args.start_id < 0:
        fail("start-id must be non-negative")

    parts: list[dict[str, Any]] = []
    part_id = args.start_id
    for row in range(rows):
        for col in range(cols):
            x = col * args.cell_width
            y = row * args.cell_height
            if x + args.cell_width > source.width or y + args.cell_height > source.height:
                continue
            image = process_crop(source, (x, y, x + args.cell_width, y + args.cell_height), args.scale, args.trim, args.padding)
            parts.append({"id": part_id, "name": f"{args.name}_{row:02d}_{col:02d}", "image": image, "frame": {"row": row, "col": col}})
            part_id += 1

    out_dir = Path(args.out)
    save_parts(parts, out_dir, {"mode": "sheet", "source": str(Path(args.input)), "name": args.name, "scale": args.scale})
    if args.preview:
        make_preview(parts, out_dir / args.preview)


def run_single(args: argparse.Namespace) -> None:
    source = load_image(Path(args.input))
    regions = parse_region_config(Path(args.regions))
    parts: list[dict[str, Any]] = []
    part_id = args.start_id
    for name, region in regions.items():
        box = normalize_box(region, source.size)
        image = process_crop(source, box, args.scale, args.trim, args.padding)
        parts.append({"id": part_id, "name": f"{args.name}_{name}", "image": image, "frame": {"region": region}})
        part_id += 1

    out_dir = Path(args.out)
    save_parts(parts, out_dir, {"mode": "single", "source": str(Path(args.input)), "name": args.name, "scale": args.scale, "regions": regions})
    if args.preview:
        make_preview(parts, out_dir / args.preview, columns=max(1, len(parts)))


def common_arguments(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--input", required=True, help="source PNG/GIF/image path")
    parser.add_argument("--out", required=True, help="output directory")
    parser.add_argument("--name", required=True, help="base name for generated parts")
    parser.add_argument("--start-id", type=int, default=1, help="first generated part ID")
    parser.add_argument("--scale", type=float, default=1.0, help="nearest-neighbor scale factor")
    parser.add_argument("--trim", action="store_true", help="trim transparent borders")
    parser.add_argument("--padding", type=int, default=0, help="transparent padding when trimming")
    parser.add_argument("--preview", default="preview.png", help="preview filename; use empty string to disable")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Create character/pet/NPC parts from images")
    sub = parser.add_subparsers(dest="command", required=True)

    sheet = sub.add_parser("sheet", help="cut a regular sprite sheet grid")
    common_arguments(sheet)
    sheet.add_argument("--cell-width", type=int, required=True)
    sheet.add_argument("--cell-height", type=int, required=True)
    sheet.add_argument("--cols", type=int, help="number of columns; defaults to complete columns")
    sheet.add_argument("--rows", type=int, help="number of rows; defaults to complete rows")
    sheet.set_defaults(func=run_sheet)

    single = sub.add_parser("single", help="cut named regions from one image")
    common_arguments(single)
    single.add_argument("--regions", required=True, help="JSON file containing named [x,y,width,height] regions")
    single.set_defaults(func=run_single)
    db_report = sub.add_parser("db-report", help="read part/item/NPC samples from MySQL and analyze PNG dimensions")
    db_report.add_argument("--config", default="Config.properties", help="properties file containing database settings")
    db_report.add_argument("--host", help="override database host")
    db_report.add_argument("--port", help="override database port")
    db_report.add_argument("--user", help="override database user")
    db_report.add_argument("--database", help="override database name")
    db_report.add_argument("--asset-root", default="data", help="asset directory to scan")
    db_report.add_argument("--limit", type=int, default=50, help="sample rows per DB table")
    db_report.add_argument("--out", default="tools/part_db_report.json", help="report JSON output")
    db_report.set_defaults(func=run_db_report)
    template = sub.add_parser("template-part", help="clone DB part frame layout and replace image IDs")
    template.add_argument("--config", default="Config.properties")
    template.add_argument("--host")
    template.add_argument("--port")
    template.add_argument("--user")
    template.add_argument("--database")
    template.add_argument("--template-head", type=int, required=True)
    template.add_argument("--template-body", type=int, required=True)
    template.add_argument("--template-leg", type=int, required=True)
    template.add_argument("--new-head", type=int, required=True)
    template.add_argument("--new-body", type=int, required=True)
    template.add_argument("--new-leg", type=int, required=True)
    template.add_argument("--head-images", required=True, help="comma-separated image IDs; count must match template head")
    template.add_argument("--body-images", required=True, help="comma-separated image IDs; count must match template body")
    template.add_argument("--leg-images", required=True, help="comma-separated image IDs; count must match template leg")
    template.add_argument("--array-head-id", type=int)
    template.add_argument("--array-head-frames", help="comma-separated image IDs for array_head_2_frames")
    template.add_argument("--out", default="tools/generated_part.json")
    template.add_argument("--write-db", action="store_true", help="also write generated rows into MySQL")
    template.set_defaults(func=run_template_part)
    return parser


def main() -> None:
    args = build_parser().parse_args()
    try:
        args.func(args)
    except KeyboardInterrupt:
        print("Cancelled", file=sys.stderr)
        raise SystemExit(130)


if __name__ == "__main__":
    main()
