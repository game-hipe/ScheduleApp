#!/usr/bin/env python3
"""Генерирует небольшой, но «неудобный» XLSX для unit-тестов парсера.

Специально воспроизводит особенности реальных файлов расписания:
- NBSP и лишние пробелы в заголовках;
- «23декабря» без пробела между числом и месяцем;
- группы с опечатками («КИТ-ВР-26- 30 СТУДЕНТОВ»);
- блок группы без строки заголовка;
- подгруппы «1пг»/«2пг»;
- объединённое по смыслу время (следующая строка без времени);
- настоящие гиперссылки XLSX (не только текст);
- строку с «Вид» без дисциплины, которую нужно пропустить.
"""
from __future__ import annotations

import io
import zipfile
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app" / "src" / "test" / "resources" / "sample_schedule.xlsx"

shared: list[str] = []
shared_index: dict[str, int] = {}


def s(value: str) -> int:
    if value not in shared_index:
        shared_index[value] = len(shared)
        shared.append(value)
    return shared_index[value]


sheets: list[dict[int, dict[str, str | int]]] = []

# Лист 1: 22 декабря 2026
sheet1: dict[int, dict[str, str | int]] = {
    1: {"A": "\u00a0Расписания учебных занятий 22 декабря 2026 года - Вторник\u00a0 (*НЕЧЕТНАЯ НЕДЕЛЯ 21.12-26.12.26)"},
    2: {"A": "КИТ-ТС-26-1 - 30 СТУДЕНТОВ"},
    3: {"B": "Время", "C": "Дисциплина", "D": "Вид", "E": "Преподаватель", "F": "Ауд.", "G": "Ссылки"},
    4: {"A": "ВТ", "B": "08:00-09:35", "C": "Математика", "D": "лек.", "E": "Иванов И.И.", "F": 301, "G": "Ссылка"},
    5: {"B": "09:50-11:25", "C": "Иностранный язык 1пг", "D": "пр", "E": "Петрова А.А.", "F": "209",
        "G": "https://example.com/english"},
    6: {"C": "Иностранный язык 2пг", "D": "пр", "E": "Сидорова В.В.", "F": "110"},
    7: {"A": "КИТ-ВР-26- 30 СТУДЕНТОВ"},
    8: {"A": "СР", "B": "08:00-09:35", "C": "История", "D": "лек.", "E": "Смирнов П.П.", "F": "12"},
    9: {"A": "КИТ-ВР-26 - 30 СТУДЕНТОВ"},
    10: {"B": "11:00-11:45", "C": "Консультация к экзамену\u00a0", "D": "конс.", "E": "Иванова А.А.", "F": "с/зал"},
    11: {"B": "12:00-12:45", "D": "л"},
    12: {"A": "Курс 2"},
    13: {"A": "КИТ-СИСА-26-1 - 33 СТУДЕНТА"},
    14: {"B": "14:00-15:35", "C": "Физика", "D": "лаб.", "E": "Орлов О.О.", "F": "5"},
}
sheets.append(sheet1)

# Лист 2: 23 декабря 2026 (без пробела между числом и месяцем)
sheet2: dict[int, dict[str, str | int]] = {
    1: {"A": "\u00a0Расписания учебных занятий 23декабря 2026 года - Среда\u00a0"},
    2: {"A": "КИТ-ТС-26-1 - 30 СТУДЕНТОВ"},
    3: {"B": "Время", "C": "Дисциплина", "D": "Вид", "E": "Преподаватель", "F": "Ауд."},
    4: {"B": "08:00-09:35", "C": "Программирование", "D": "пр", "E": "Козлов К.К.", "F": "404"},
    5: {"A": "КИТ-СИСА-26-2 - 32 СТУДЕНТА"},
    6: {"B": "09:50-11:25", "C": "Базы данных 2пг", "D": "л/р", "E": "Алексеева Л.Н.", "F": "9"},
    7: {"B": "11:40-13:15", "C": "Базы данных 1пг", "D": "л/р", "E": "Петрова А.Г.", "F": "405"},
    8: {"B": "14:00-15:35", "C": "Сессия"},
}
sheets.append(sheet2)

# Индексы shared strings нужно собрать до записи XML
for sheet in sheets:
    for row in sheet.values():
        for value in row.values():
            if isinstance(value, str):
                s(value)


def col_index(letter: str) -> int:
    result = 0
    for ch in letter:
        result = result * 26 + ord(ch) - 64
    return result - 1


def cell_xml(ref: str, value: str | int) -> str:
    if isinstance(value, str):
        return f'<c r="{ref}" t="s"><v>{s(value)}</v></c>'
    return f'<c r="{ref}"><v>{value}</v></c>'


def sheet_xml(rows: dict[int, dict[str, str | int]], hyperlink_ref: str | None = None) -> bytes:
    out: list[str] = []
    max_col = 0
    for number in sorted(rows):
        row = rows[number]
        max_col = max(max_col, max(col_index(c) for c in row))
        cells = "".join(cell_xml(f"{col}{number}", row[col]) for col in sorted(row, key=col_index))
        out.append(f'<row r="{number}">{cells}</row>')
    last_col = chr(ord("A") + max_col)
    hyperlinks = ""
    if hyperlink_ref:
        hyperlinks = f'<hyperlinks><hyperlink ref="{hyperlink_ref}" r:id="rId1"/></hyperlinks>'
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        f'<dimension ref="A1:{last_col}{max(rows)}"/>'
        f'<sheetData>{"".join(out)}</sheetData>'
        f'{hyperlinks}'
        '</worksheet>'
    ).encode("utf-8")


def write_xlsx() -> None:
    sheet_paths = ["xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml"]
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        + "".join(
            f'<Override PartName="/{path}" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
            for path in sheet_paths
        )
        + '<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>'
        '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
        '</Types>'
    ).encode("utf-8")

    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
        '</Relationships>'
    ).encode("utf-8")

    workbook = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        '<sheets>'
        '<sheet name="221226" sheetId="1" r:id="rId1"/>'
        '<sheet name="231226" sheetId="2" r:id="rId2"/>'
        '</sheets>'
        '</workbook>'
    ).encode("utf-8")

    workbook_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
        '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>'
        '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>'
        '<Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>'
        '</Relationships>'
    ).encode("utf-8")

    styles = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        '<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>'
        '<fills count="1"><fill><patternFill patternType="none"/></fill></fills>'
        '<borders count="1"><border/></borders>'
        '<cellStyleXfs count="1"><xf/></cellStyleXfs>'
        '<cellXfs count="1"><xf xfId="0"/></cellXfs>'
        '</styleSheet>'
    ).encode("utf-8")

    shared_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        f'count="{len(shared)}" uniqueCount="{len(shared)}">'
        + "".join(f'<si><t xml:space="preserve">{escape(text)}</t></si>' for text in shared)
        + '</sst>'
    ).encode("utf-8")

    sheet1_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" '
        'Target="https://example.com/math" TargetMode="External"/>'
        '</Relationships>'
    ).encode("utf-8")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(OUT, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("[Content_Types].xml", content_types)
        archive.writestr("_rels/.rels", root_rels)
        archive.writestr("xl/workbook.xml", workbook)
        archive.writestr("xl/_rels/workbook.xml.rels", workbook_rels)
        archive.writestr("xl/styles.xml", styles)
        archive.writestr("xl/sharedStrings.xml", shared_xml)
        archive.writestr("xl/worksheets/sheet1.xml", sheet_xml(sheets[0], hyperlink_ref="G4"))
        archive.writestr("xl/worksheets/_rels/sheet1.xml.rels", sheet1_rels)
        archive.writestr("xl/worksheets/sheet2.xml", sheet_xml(sheets[1]))

    print(f"written: {OUT} ({OUT.stat().st_size} bytes)")


if __name__ == "__main__":
    write_xlsx()
