"""Whim 声明式插件运行器。仅宿主提供 Python 代码，插件提供参数化 SQLite 语句。"""
import base64
import json
import sqlite3
import sys
import time
from urllib.parse import urlsplit

MAX_IMAGE = 2 * 1024 * 1024
MAX_ROWS = 150
SAFE_FUNCTIONS = set("abs changes coalesce count datetime ifnull instr length lower max min nullif round substr trim upper".split())


def require(condition, message):
    if not condition:
        raise ValueError(message)


def arguments(rules, supplied):
    require(isinstance(supplied, dict) and not (supplied.keys() - rules.keys()), "操作包含未声明的参数")
    values = {}
    for name, spec in rules.items():
        require(name.isascii() and name.isidentifier() and not name.startswith("_"), "参数名称无效")
        value = supplied.get(name, spec.get("default"))
        if value is None:
            require(not spec.get("required"), "缺少参数 " + name)
        elif spec["type"] == "integer":
            require(type(value) is int and spec.get("min", -2147483648) <= value <= spec.get("max", 2147483647), "整数超出范围 " + name)
        elif spec["type"] in ("text", "url"):
            require(type(value) is str, "文本参数无效 " + name)
            value = value.strip()
            require(len(value) <= spec.get("length", 2048) and (value or not spec.get("required")), "文本长度无效 " + name)
            if value and spec["type"] == "url":
                uri = urlsplit(value)
                require(uri.scheme in ("http", "https") and uri.hostname and uri.username is None and uri.password is None
                        and not any(c.isspace() or ord(c) < 32 or c == chr(92) for c in value), "下载地址必须为有效的 HTTP 或 HTTPS 链接")
            value = value or None
        else:
            raise ValueError("不支持的参数类型")
        if value is not None and "enum" in spec:
            require(value in spec["enum"], "参数选项无效 " + name)
        values[name] = value
    return values


def run(request):
    program = request["program"]
    operations = program["operations"]
    require(program.get("format") == 1 and 0 < len(operations) <= 64, "运行描述格式无效")
    db = sqlite3.connect(":memory:", cached_statements=0)
    if request.get("database"):
        image = base64.b64decode(request["database"], validate=True)
        require(len(image) <= MAX_IMAGE, "插件私有数据库超过上限")
        db.deserialize(image)
    db.row_factory = sqlite3.Row
    db.execute("PRAGMA temp_store=MEMORY")
    db.execute("PRAGMA trusted_schema=OFF")
    db.execute("PRAGMA max_page_count=512")
    db.setlimit(sqlite3.SQLITE_LIMIT_LENGTH, 160000)
    db.setlimit(sqlite3.SQLITE_LIMIT_EXPR_DEPTH, 64)
    db.setlimit(sqlite3.SQLITE_LIMIT_COLUMN, 80)
    db.setlimit(sqlite3.SQLITE_LIMIT_ATTACHED, 0)
    db.setlimit(sqlite3.SQLITE_LIMIT_SQL_LENGTH, 32000)
    deadline = time.monotonic() + 2
    db.set_progress_handler(lambda: int(time.monotonic() >= deadline), 500)
    activate = request["action"] == "enable"
    op = {} if activate else operations[request["name"]]
    mode = op.get("mode", "read")
    require(mode in ("read", "write"), "未知操作类型")
    readonly = not activate and mode == "read"
    if readonly:
        db.execute("PRAGMA query_only=ON")
    reads = {sqlite3.SQLITE_SELECT, sqlite3.SQLITE_READ}
    writes = {sqlite3.SQLITE_INSERT, sqlite3.SQLITE_UPDATE, sqlite3.SQLITE_DELETE}
    ddl = {sqlite3.SQLITE_CREATE_TABLE, sqlite3.SQLITE_CREATE_INDEX}
    def authorize(action, first, second, database, origin):
        if database not in (None, "main") or origin is not None:
            return sqlite3.SQLITE_DENY
        allowed = (action in reads or (action == sqlite3.SQLITE_FUNCTION and (second or "").lower() in SAFE_FUNCTIONS)
                   or (activate and (action in ddl or (action in writes and first == "sqlite_master") or action == sqlite3.SQLITE_REINDEX))
                   or (not activate and not readonly and action in writes and not (first or "").startswith("sqlite_")))
        return sqlite3.SQLITE_OK if allowed else sqlite3.SQLITE_DENY
    db.execute("BEGIN")
    db.set_authorizer(authorize)
    result = None
    released = []
    if activate:
        require(0 < len(program["schema"]) <= 32, "插件私有表定义无效")
        for statement in program["schema"]:
            db.execute(statement)
        for name, item in operations.items():
            require(item.get("mode") in ("read", "write") and (not item.get("public") or
                    (item["public"] in ("json", "download") and item["mode"] == "read")), "操作声明无效 " + name)
            require(not item.get("acceptFile") or (item["mode"] == "write" and program.get("fileReferences")),
                    "附件操作必须持久保存并声明引用 " + name)
    else:
        params = arguments(op.get("inputs", {}), request.get("args") or {})
        params.update(request["context"])
        for check in op.get("checks", []):
            require(db.execute(check["sql"], params).fetchone()[0], check["error"])
        references = program.get("fileReferences") if not readonly else None
        previous = {row[0] for row in db.execute(references)} if references else set()
        for statement in op.get("statements", []):
            db.execute(statement, params)
        if references:
            current = {row[0] for row in db.execute(references)}
            require(not params.get("_fileKey") or params["_fileKey"] in current, "操作未保存上传附件的引用")
            released = list(previous - current)
        if "query" in op:
            rows = db.execute(op["query"], params).fetchmany(MAX_ROWS + 1)
            require(len(rows) <= MAX_ROWS, "请缩小查询范围")
            rows = [dict(row) for row in rows]
            for row in rows:
                for key in op.get("booleans", []):
                    if key in row:
                        row[key] = bool(row[key])
            if "total" in op:
                count = db.execute(op["total"], params).fetchone()[0]
                result = {"total": count, "data": rows, "currentPage": params["pageNum"], "size": params["pageSize"]}
            else:
                result = (rows[0] if rows else None) if op.get("one") else rows
    db.set_authorizer(None)
    db.commit()
    output = {"data": result, "released": released}
    if not readonly:
        image = db.serialize()
        require(len(image) <= MAX_IMAGE, "插件私有记录已达到 2 MiB 上限")
        output["database"] = base64.b64encode(image).decode("ascii")
    return output


if __name__ == "__main__":
    if sys.platform.startswith("linux"):
        import resource
        resource.setrlimit(resource.RLIMIT_AS, (128 * 1024 * 1024, 128 * 1024 * 1024))
        resource.setrlimit(resource.RLIMIT_CPU, (4, 4))
    try:
        answer = run(json.loads(sys.stdin.buffer.read(4 * 1024 * 1024 + 1)))
    except ValueError as error:
        answer = {"error": str(error)}
    except (sqlite3.Error, TypeError, KeyError, IndexError, OverflowError):
        answer = {"error": "插件数据操作失败，请检查插件声明、版本状态和输入"}
    sys.stdout.buffer.write(json.dumps(answer, ensure_ascii=False, allow_nan=False).encode("utf-8"))
