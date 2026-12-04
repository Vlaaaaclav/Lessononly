# Lessonly backup format

## Purpose and scope

`.lessonly` is the canonical portable backup format. The app continues to use Room
as its transactional runtime database and Preferences DataStore for Android settings;
the schedule, class-schedule, and one-off-schedule payloads in Room are now stored
as CBOR envelopes. This separates the database engine from the portable file format.

Existing `.json` backups remain importable and exportable. Importing legacy JSON
validates it first and writes the recovered models into the CBOR-backed Room rows.
The source file is never edited or deleted. Existing Room JSON rows are read using
the legacy decoder and rewritten to CBOR on the next read. Before a row is rewritten,
its original JSON is archived in `legacy_payload_backups` in the same Room
transaction. This includes schedule plans, class schedules, one-off schedules, and
undo snapshots.

## Binary file layout

All multibyte header values use network byte order (big endian). The fixed header is
68 bytes:

| Offset | Size | Meaning |
| --- | ---: | --- |
| 0 | 8 | ASCII magic `LESSONLY` |
| 8 | 2 | Format major version (`1`) |
| 10 | 2 | Format minor version (`0`) |
| 12 | 4 | Payload schema version |
| 16 | 8 | Creation time, Unix epoch milliseconds |
| 24 | 8 | Last modification time, Unix epoch milliseconds |
| 32 | 4 | CBOR payload length |
| 36 | 32 | SHA-256 digest |
| 68 | variable | CBOR payload |

SHA-256 is calculated over the version/timestamp/length fields (offsets 8–35)
followed by the entire CBOR payload. It detects accidental corruption; it is not an
authentication signature and does not protect against a maliciously modified file.

The payload is a CBOR map. Its `format` and `version` fields use the existing
`lessonwidget-backup` model (currently JSON backup version 4). Structured JSON
strings such as bell profiles, events, notification history, and widget settings are
encoded as CBOR maps/arrays rather than embedded JSON text. Widget background image
bytes are stored as CBOR byte strings in `widgetImages`. Unknown map keys are
retained by the CBOR reader/writer and by backup import/export where their model
locations are still present.

## Schema and migrations

The file format has independent major/minor and payload schema versions. Files with
an older supported schema are migrated one version at a time. Schema 1 to 2 adds an
empty `extensions` map if it is absent; all other fields are copied unchanged.
Files with a newer major/minor or schema version are rejected with an
“unsupported version” error, not reported as corrupt.

Room payloads carry a type tag (`local-schedule-plan`, `class-schedule`,
`daily-schedule-slots`, or `change-history`) and use the same validated Lessonly
CBOR envelope. Legacy plain JSON payloads are detected by the absence of the
`lessonly:cbor:` prefix. Room/SQLite transactions protect conversion and archive
updates; old columns and legacy JSON decoders remain in place, so no table is
dropped during conversion.

## Integrity, limits, and atomic files

Files are limited to 64 MiB. The reader validates magic, supported versions,
timestamps, declared length, checksum, CBOR structure, duplicate map keys, nesting
depth, and item counts before returning the payload. Malformed files fail before
the backup importer changes application state.

`LessonlyFileFormat.writeAtomically` writes and syncs a sibling temporary file,
re-reads and validates it, then replaces the destination with an atomic filesystem
move. If the destination filesystem cannot provide atomic replacement, the write
fails without replacing the original. Android document providers do not all expose
atomic rename; when exporting through the system file picker, the data is validated
before opening the selected destination, but final provider-level atomicity depends
on that provider.

The app does not encrypt these files. Backups can contain schedules, settings,
notification history, and widget images; users should store them privately. Adding
encryption would require a separately designed key recovery and rotation flow.

## JSON compatibility and export

The format detector accepts `.lessonly` by magic and legacy JSON by its first
non-whitespace character (including a UTF-8 BOM). The JSON importer continues to
accept backup versions 1–4, validates supported fields, and fills defaults for
fields that older versions did not contain. Unknown JSON fields are retained in a
private extension snapshot and merged into subsequent exports where possible.

The JSON exporter emits the existing version-4 structure so older Lessonly releases
can continue to read it. JSON does not support CBOR byte strings or widget image
contents, so the UI warns before exporting JSON. The `.lessonly` archive includes
those images and the latest undo snapshot.

## Adding fields

Add model fields with compatible defaults, update the backup conversion and
validation code, and add round-trip tests. If an existing field changes meaning or
shape, increment the payload schema and add a single-step migration that preserves
unrecognized keys. Never reuse a field name with a different type. Keep JSON
version-4 export behavior explicit and warn before omitting data unsupported by
that format.
