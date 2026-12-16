"""将设备 SDK 示例的 Maven 与 Vite 产物组装成一个可安装的 ZIP。"""

import hashlib
import json
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
MAX_ENTRY_COUNT = 4096
MAX_SOURCE_BYTES = 256 * 1024
MAX_EXPANDED_BYTES = 256 * 1024 * 1024
MAX_ARCHIVE_BYTES = 64 * 1024 * 1024


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def package() -> None:
    manifest_file = ROOT / "whim-plugin.json"
    manifest = json.loads(manifest_file.read_text(encoding="utf-8"))
    classes = ROOT / "backend" / "target" / "classes"
    dependencies = ROOT / "backend" / "target" / "dependency"
    frontend = ROOT / "frontend" / "dist" / "page.js"
    entry_class = classes / (manifest["backendEntry"].replace(".", "/") + ".class")
    if not entry_class.is_file() or not frontend.is_file():
        raise SystemExit("缺少入口产物：请先构建 backend 和 frontend，再打包。")
    if frontend.stat().st_size > MAX_SOURCE_BYTES:
        raise SystemExit("前端入口超出 256 KiB；请检查是否把宿主依赖重复打进插件。")
    entries = {"whim-plugin.json": manifest_file, manifest["frontendEntry"]: frontend}
    for source in sorted(classes.rglob("*")):
        if source.is_symlink():
            raise SystemExit("插件产物不可包含符号链接。")
        if source.is_file():
            entries[f"classes/{source.relative_to(classes).as_posix()}"] = source
    if dependencies.is_dir():
        for source in sorted(dependencies.glob("*.jar")):
            if source.is_symlink() or not source.is_file():
                raise SystemExit("插件依赖必须是普通的 JAR 文件。")
            entries[f"lib/{source.name}"] = source
    if len(entries) > MAX_ENTRY_COUNT:
        raise SystemExit("插件包条目数超过宿主限制。")
    if sum(source.stat().st_size for source in entries.values()) > MAX_EXPANDED_BYTES:
        raise SystemExit("插件包展开大小超过宿主限制。")

    output = ROOT / "dist"
    output.mkdir(exist_ok=True)
    destination = output / f"{manifest['pluginId']}-{manifest['version']}.zip"
    with NamedTemporaryFile(dir=output, suffix=".zip", delete=False) as staging:
        staged_path = Path(staging.name)
    try:
        with ZipFile(staged_path, "w", compression=ZIP_DEFLATED, compresslevel=9) as archive:
            for name, source in sorted(entries.items()):
                entry = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                archive.writestr(entry, source.read_bytes(), compress_type=ZIP_DEFLATED, compresslevel=9)
        if staged_path.stat().st_size > MAX_ARCHIVE_BYTES:
            raise SystemExit("插件 ZIP 超过 64 MiB。")
        digest = sha256(staged_path)
        if destination.exists():
            existing_digest = sha256(destination)
            if existing_digest != digest:
                raise SystemExit("该版本已输出不同内容；保留原包并提高插件版本后再打包。")
        else:
            staged_path.replace(destination)
        print(f"{destination}\nSHA-256 {digest}")
    finally:
        staged_path.unlink(missing_ok=True)


if __name__ == "__main__":
    package()
