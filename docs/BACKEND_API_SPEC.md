# Lapor Lokal — Go Backend, Database & REST API Specification

Version: `1.0`
Target Runtime: **Go 1.22+** (standard library `net/http` `http.ServeMux`, CGO-free binary)
Target Client: **Lapor Lokal Android App** (`com.lapor.lokal`)

This document is a self-contained implementation specification. A backend developer or second AI agent should be able to build, test, and deploy the entire backend from this file alone, and the Android app will connect to it by swapping `FakeLaporRepository` for an HTTP implementation of `LaporRepository`.

---

## 1. Architecture & Technology Recommendations

Keep the backend simple, portable, and single-binary friendly:

| Layer | Choice | Notes |
| :--- | :--- | :--- |
| **Language** | Go `1.22+` | Uses built-in method + path routing (`POST /api/reports/{id}/vote`), no heavy framework required. |
| **Database** | SQLite via `modernc.org/sqlite` (default) | Pure-Go (no CGO / gcc). Enable `PRAGMA foreign_keys = ON;` and `PRAGMA journal_mode = WAL;`. Schema below is standard SQL so it can also run on MySQL/PostgreSQL with minor type tweaks. |
| **Password Hashing** | `golang.org/x/crypto/bcrypt` | Use `bcrypt.DefaultCost`. Never return `password_hash` in any JSON response. |
| **Authentication** | Opaque Bearer Token in DB (`user_sessions`) | 32 random bytes (`crypto/rand`) hex-encoded (64 chars). Stored in DB so banning or deleting a user revokes all sessions **immediately**. |
| **Photo Storage** | Local Disk (`UPLOAD_DIR`) served by Go | Multipart upload endpoint (`POST /api/uploads`) validates MIME type via magic bytes, saves under `UPLOAD_DIR/YYYY/MM/<uuid>.<ext>`, served at `GET /uploads/...`. |
| **Timestamps** | Unix Epoch Milliseconds (`INTEGER` / `int64`) | Eliminates WIB/UTC timezone parsing bugs between Go, SQLite, and Android (`Long`). |

### Recommended Go Project Structure

```text
lapor-lokal-backend/
├── go.mod
├── .env.example
├── cmd/
│   └── server/
│       └── main.go              # Bootstraps config, DB, migrations, seed, router, HTTP server
└── internal/
    ├── config/config.go         # Loads env vars (PORT, DB_PATH, UPLOAD_DIR, rate-limit settings)
    ├── db/
    │   ├── db.go                # Opens SQLite, applies pragmas, runs migrations & seed
    │   └── schema.sql           # DDL below (embedded via //go:embed)
    ├── model/models.go          # Go structs + JSON tags matching this spec
    ├── storage/photo.go         # Disk photo validation, save, delete, static handler
    ├── middleware/auth.go       # Bearer token lookup, banned check, RequireAuth, RequireAdmin
    └── handler/
        ├── auth.go              # /api/auth/*
        ├── upload.go            # /api/uploads
        ├── reports.go           # /api/reports/*
        └── admin.go             # /api/admin/*
```

### Configuration (`.env`)

```env
PORT=8080
BASE_URL=http://127.0.0.1:8080
DB_PATH=./data/lapor_lokal.db
UPLOAD_DIR=./data/uploads
MAX_UPLOAD_MB=10
SESSION_TTL_DAYS=30
RATE_LIMIT_RADIUS_METERS=100
RATE_LIMIT_COOLDOWN_HOURS=24
SEED_ADMIN_EMAIL=admin@lapor.id
SEED_ADMIN_PASSWORD=admin123
SEED_ADMIN_NAME=Admin Infrastruktur
SEED_DEMO_DATA=false
```

---

## 2. Database Schema (SQLite DDL)

Run these pragmas on every connection / pool initialization:

```sql
PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;
PRAGMA busy_timeout = 5000;
```

### Tables

```sql
-- 1. Users (Warga & Admin)
CREATE TABLE IF NOT EXISTS users (
    id              TEXT PRIMARY KEY,              -- UUID v4 (e.g. "usr_...")
    name            TEXT NOT NULL,
    email           TEXT NOT NULL UNIQUE COLLATE NOCASE,
    password_hash   TEXT NOT NULL,                 -- bcrypt hash
    role            TEXT NOT NULL DEFAULT 'USER'   -- 'USER' | 'ADMIN'
                    CHECK (role IN ('USER', 'ADMIN')),
    is_banned       INTEGER NOT NULL DEFAULT 0     -- 0 = active, 1 = banned
                    CHECK (is_banned IN (0, 1)),
    ban_reason      TEXT,                          -- nullable, set when is_banned = 1
    banned_at       INTEGER,                       -- unix ms, nullable
    created_at      INTEGER NOT NULL               -- unix ms
);

-- 2. Auth Sessions (Bearer Tokens)
CREATE TABLE IF NOT EXISTS user_sessions (
    token           TEXT PRIMARY KEY,              -- 64-char crypto/rand hex
    user_id         TEXT NOT NULL,
    expires_at      INTEGER NOT NULL,              -- unix ms
    created_at      INTEGER NOT NULL,              -- unix ms
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_sessions_user_id ON user_sessions(user_id);
CREATE INDEX IF NOT EXISTS idx_sessions_expires_at ON user_sessions(expires_at);

-- 3. Uploaded Photos Metadata
CREATE TABLE IF NOT EXISTS uploads (
    id              TEXT PRIMARY KEY,              -- UUID v4
    uploader_id     TEXT,                          -- nullable if user deleted
    relative_path   TEXT NOT NULL UNIQUE,          -- e.g. "2026/12/a1b2c3.jpg"
    mime_type       TEXT NOT NULL,                 -- image/jpeg | image/png | image/webp
    size_bytes      INTEGER NOT NULL,
    created_at      INTEGER NOT NULL,              -- unix ms
    FOREIGN KEY (uploader_id) REFERENCES users(id) ON DELETE SET NULL
);

-- 4. Infrastructure Reports (Pengaduan)
CREATE TABLE IF NOT EXISTS reports (
    id              TEXT PRIMARY KEY,              -- UUID v4
    title           TEXT NOT NULL,
    description     TEXT NOT NULL,
    category        TEXT NOT NULL
                    CHECK (category IN (
                        'JALAN_RUSAK',
                        'LAMPU_JALAN',
                        'DRAINASE',
                        'TROTOAR_JEMBATAN',
                        'FASILITAS_UMUM'
                    )),
    author_id       TEXT,                          -- nullable if user deleted by admin
    author_name     TEXT NOT NULL,                 -- immutable snapshot of reporter name
    photo_url       TEXT,                          -- e.g. "/uploads/2026/12/xxx.jpg" (nullable)
    latitude        REAL NOT NULL,
    longitude       REAL NOT NULL,
    address         TEXT NOT NULL,
    status          TEXT NOT NULL DEFAULT 'MENUNGGU'
                    CHECK (status IN ('MENUNGGU', 'DIPROSES', 'SELESAI')),
    created_at      INTEGER NOT NULL,              -- unix ms
    updated_at      INTEGER NOT NULL,              -- unix ms
    FOREIGN KEY (author_id) REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS idx_reports_status ON reports(status);
CREATE INDEX IF NOT EXISTS idx_reports_author_id ON reports(author_id);
CREATE INDEX IF NOT EXISTS idx_reports_created_at ON reports(created_at DESC);

-- 5. Report Votes (Setuju / Tidak Setuju — 1 vote per user per report)
CREATE TABLE IF NOT EXISTS report_votes (
    report_id       TEXT NOT NULL,
    user_id         TEXT NOT NULL,
    vote_type       TEXT NOT NULL
                    CHECK (vote_type IN ('AGREE', 'DISAGREE')),
    created_at      INTEGER NOT NULL,              -- unix ms
    PRIMARY KEY (report_id, user_id),
    FOREIGN KEY (report_id) REFERENCES reports(id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_votes_report_id ON report_votes(report_id);

-- 6. Report Comments & Additional Photo Evidence
CREATE TABLE IF NOT EXISTS report_comments (
    id              TEXT PRIMARY KEY,              -- UUID v4
    report_id       TEXT NOT NULL,
    author_id       TEXT,                          -- nullable if user deleted by admin
    author_name     TEXT NOT NULL,                 -- snapshot
    text            TEXT NOT NULL,
    photo_url       TEXT,                          -- optional evidence photo URL
    created_at      INTEGER NOT NULL,              -- unix ms
    FOREIGN KEY (report_id) REFERENCES reports(id) ON DELETE CASCADE,
    FOREIGN KEY (author_id) REFERENCES users(id) ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS idx_comments_report_id ON report_comments(report_id);

-- 7. Completion Proof (Bukti Penyelesaian — 1 per completed report)
CREATE TABLE IF NOT EXISTS completion_proofs (
    id                   TEXT PRIMARY KEY,         -- UUID v4
    report_id            TEXT NOT NULL UNIQUE,
    completed_by_user_id TEXT,                     -- nullable if user deleted
    completed_by_name    TEXT NOT NULL,            -- snapshot
    note                 TEXT NOT NULL,
    photo_url            TEXT,                     -- proof photo URL
    completed_at         INTEGER NOT NULL,         -- unix ms
    FOREIGN KEY (report_id) REFERENCES reports(id) ON DELETE CASCADE,
    FOREIGN KEY (completed_by_user_id) REFERENCES users(id) ON DELETE SET NULL
);
```

### Schema Design Guarantees
1. **Safe User Deletion (`ON DELETE SET NULL` + Name Snapshot):** When an admin deletes a violating user, their active sessions and votes cascade-delete, while historical reports, comments, and completion proofs remain valid without foreign-key crashes.
2. **Instant Ban Enforcement:** When an admin bans a user, update `users.is_banned = 1`, `ban_reason`, `banned_at`, **and** execute `DELETE FROM user_sessions WHERE user_id = ?` in the same transaction.
3. **Seeded Admin Account:** On server startup, if no `ADMIN` exists, insert the default admin from `SEED_ADMIN_*` env vars with a bcrypt-hashed password.

---

## 3. Photo Storage Mechanism (Go)

Keep photo uploads decoupled from JSON payloads via a dedicated upload endpoint so the Android app can reuse the same upload flow for:
- Initial report photos (`reports.photo_url`)
- Additional evidence photos in comments (`report_comments.photo_url`)
- Completion proof photos (`completion_proofs.photo_url`)

### Upload Flow
1. Client sends `POST /api/uploads` with `Content-Type: multipart/form-data` and form field name `file` (authenticated with Bearer token).
2. Server enforces a hard request body limit using `http.MaxBytesReader(w, r.Body, maxBytes)` (default `10 MB`).
3. Server reads the first 512 bytes and checks MIME type via `http.DetectContentType(head)` (never trust `header.Filename` or client `Content-Type`):
   - Allowed types and mapped extensions:
     - `image/jpeg` -> `.jpg`
     - `image/png` -> `.png`
     - `image/webp` -> `.webp`
   - Any other MIME type -> return `400 Bad Request` (`INVALID_FILE_TYPE`).
4. Server generates a collision-free path:
   - `relPath := fmt.Sprintf("%04d/%02d/%s%s", now.Year(), now.Month(), uuid.NewString(), ext)`
   - Full disk path: `filepath.Join(uploadDir, relPath)` (create parent directories with `os.MkdirAll(..., 0755)`).
   - Write atomically (write to temp file in same dir, then `os.Rename`).
5. Insert metadata row into `uploads` table.
6. Return `201 Created`:
   ```json
   {
     "id": "upl_9f82c1d0-...",
     "photo_url": "/uploads/2026/12/9f82c1d0-....jpg",
     "mime_type": "image/jpeg",
     "size_bytes": 248192
   }
   ```
7. Client sends the returned `photo_url` string in `POST /api/reports`, `POST /api/reports/{id}/comments`, or `POST /api/reports/{id}/complete`.

### Serving Stored Photos (`GET /uploads/{path...}`)
- Serve files strictly from `UPLOAD_DIR` using `http.StripPrefix("/uploads/", http.FileServer(http.Dir(uploadDir)))` (reject directory listing by returning `404` on directories).
- Set response headers:
  - `X-Content-Type-Options: nosniff`
  - `Cache-Control: public, max-age=31536000, immutable`
- Do **not** require `Authorization` header on `GET /uploads/...` so Android's Coil (`AsyncImage`) can load image URLs directly without custom auth headers. (UUID paths are unguessable.)

---

## 4. REST API Conventions

### Base URL & Headers
- Base path: `/api`
- Request/Response body: `application/json; charset=utf-8` (except `POST /api/uploads` which is `multipart/form-data`).
- Authentication header for protected endpoints:
  ```http
  Authorization: Bearer <64-char-session-token>
  ```

### Standard Error Response
Every `4xx` / `5xx` error returns JSON with at least `error` (machine-readable code) and `message` (Indonesian human-readable message shown in Android UI):

```json
{
  "error": "VALIDATION_ERROR",
  "message": "Judul, deskripsi, dan alamat lokasi wajib diisi."
}
```

### Standard Error Codes

| HTTP Status | `error` Code | When Returned |
| :--- | :--- | :--- |
| `400` | `VALIDATION_ERROR` | Missing/invalid fields, bad coordinates, invalid enum. |
| `400` | `INVALID_FILE_TYPE` | Uploaded file is not JPEG/PNG/WebP. |
| `400` | `CANNOT_MODIFY_ADMIN` | Admin attempted to ban or delete an Admin account. |
| `401` | `UNAUTHORIZED` | Missing, invalid, or expired Bearer token; wrong login password. |
| `403` | `ACCOUNT_BANNED` | Account is banned (includes `ban_reason` field). |
| `403` | `FORBIDDEN` | Non-admin user called an `/api/admin/*` route. |
| `404` | `NOT_FOUND` | Report, user, or comment ID does not exist. |
| `409` | `EMAIL_EXISTS` | Email already registered during signup. |
| `409` | `ALREADY_COMPLETED` | Report is already `SELESAI` when calling `/complete`. |
| `413` | `FILE_TOO_LARGE` | Uploaded photo exceeds `MAX_UPLOAD_MB`. |
| `429` | `RATE_LIMITED` | Active report already exists within 100m & 24h (includes `existing_report`, `distance_meters`, `cooldown_hours`). |

### Auth Middleware Rules
For every protected route:
1. Parse `Authorization: Bearer <token>`. If missing -> `401 UNAUTHORIZED`.
2. Look up session joined with `users` where `expires_at > now_ms`. If not found -> `401 UNAUTHORIZED`.
3. If `user.is_banned == 1` -> delete session and return `403 ACCOUNT_BANNED` with `ban_reason`.
4. For `/api/admin/*` routes, additionally check `user.role == "ADMIN"`. Otherwise -> `403 FORBIDDEN`.

---

## 5. REST API Endpoints Specification

### 5.1 Health Check

#### `GET /api/health` (Public)
**Response `200 OK`:**
```json
{
  "status": "ok",
  "time_millis": 1766320000000
}
```

---

### 5.2 Authentication

#### `POST /api/auth/register` (Public)
Creates a new `USER` account and logs them in immediately.

**Request:**
```json
{
  "name": "Budi Santoso",
  "email": "budi@lapor.id",
  "password": "password123"
}
```
Validation: `name` non-empty, valid `email`, `password` length >= 6.

**Response `201 Created`:**
```json
{
  "token": "9c3a7e...64hexchars...",
  "user": {
    "id": "usr_...",
    "name": "Budi Santoso",
    "email": "budi@lapor.id",
    "role": "USER",
    "is_banned": false,
    "ban_reason": null
  }
}
```
Errors: `400 VALIDATION_ERROR`, `409 EMAIL_EXISTS`.

---

#### `POST /api/auth/login` (Public)
Authenticates a user or admin. **Must check `is_banned` after password verification and return the ban reason.**

**Request:**
```json
{
  "email": "budi@lapor.id",
  "password": "password123"
}
```

**Response `200 OK`:**
```json
{
  "token": "9c3a7e...64hexchars...",
  "user": {
    "id": "usr_...",
    "name": "Budi Santoso",
    "email": "budi@lapor.id",
    "role": "USER",
    "is_banned": false,
    "ban_reason": null
  }
}
```

**Response `403 Forbidden` (when user is banned):**
```json
{
  "error": "ACCOUNT_BANNED",
  "message": "Akun Anda telah diblokir oleh Admin.",
  "ban_reason": "Mengirim laporan palsu dan komentar tidak pantas berulang kali."
}
```

**Response `401 Unauthorized` (wrong password or deleted/non-existent account):**
```json
{
  "error": "UNAUTHORIZED",
  "message": "Email atau kata sandi salah, atau akun sudah dihapus."
}
```

---

#### `POST /api/auth/logout` (Auth Required)
Deletes the current Bearer token from `user_sessions`.

**Response `200 OK`:**
```json
{
  "message": "Berhasil keluar."
}
```

---

#### `GET /api/auth/me` (Auth Required)
Returns the currently authenticated user (used by Android on app startup to check if session is still valid and not banned).

**Response `200 OK`:**
```json
{
  "id": "usr_...",
  "name": "Budi Santoso",
  "email": "budi@lapor.id",
  "role": "USER",
  "is_banned": false,
  "ban_reason": null
}
```

---

### 5.3 Photo Upload

#### `POST /api/uploads` (Auth Required)
`Content-Type: multipart/form-data`, form field: `file`.

**Response `201 Created`:**
```json
{
  "id": "upl_...",
  "photo_url": "/uploads/2026/12/f72a1c0b-....jpg",
  "mime_type": "image/jpeg",
  "size_bytes": 182340
}
```
Errors: `400 VALIDATION_ERROR`, `400 INVALID_FILE_TYPE`, `413 FILE_TOO_LARGE`.

---

### 5.4 Reports (Pengaduan)

#### Report JSON Object Shape (Summary — used in lists & map)
```json
{
  "id": "rep_...",
  "title": "Jalan Berlubang Parah di Jl. M.H. Thamrin",
  "description": "Lubang cukup dalam di jalur kiri dekat halte.",
  "category": "JALAN_RUSAK",
  "author_id": "usr_...",
  "author_name": "Budi Santoso",
  "photo_url": "/uploads/2026/12/abc.jpg",
  "latitude": -6.1865,
  "longitude": 106.8235,
  "address": "Jl. M.H. Thamrin No. 12, Jakarta Pusat",
  "status": "MENUNGGU",
  "created_at_millis": 1766312000000,
  "agree_count": 2,
  "disagree_count": 0,
  "my_vote": "AGREE",
  "comment_count": 2,
  "has_completion_proof": false
}
```
Note: `my_vote` is `"AGREE"`, `"DISAGREE"`, or `null` (computed for the authenticated caller).

---

#### `GET /api/reports` (Auth Required)
Lists reports ordered by `created_at DESC` (newest first). Used by Home feed, Map screen, and History screen.

**Optional Query Parameters:**
- `status`: `MENUNGGU` | `DIPROSES` | `SELESAI`
- `category`: `JALAN_RUSAK` | `LAMPU_JALAN` | `DRAINASE` | `TROTOAR_JEMBATAN` | `FASILITAS_UMUM`
- `mine`: `true` (filters to reports where `author_id == current_user.id`, used by **History Pengaduan**)

**Response `200 OK`:**
```json
{
  "reports": [
    { "...Report Summary..." }
  ]
}
```

---

#### `GET /api/reports/{id}` (Auth Required)
Returns full report detail including `comments` (ordered oldest-to-newest) and `completion_proof` (if completed).

**Response `200 OK`:**
```json
{
  "id": "rep_...",
  "title": "Jalan Berlubang Parah di Jl. M.H. Thamrin",
  "description": "Lubang cukup dalam di jalur kiri dekat halte.",
  "category": "JALAN_RUSAK",
  "author_id": "usr_...",
  "author_name": "Budi Santoso",
  "photo_url": "/uploads/2026/12/abc.jpg",
  "latitude": -6.1865,
  "longitude": 106.8235,
  "address": "Jl. M.H. Thamrin No. 12, Jakarta Pusat",
  "status": "SELESAI",
  "created_at_millis": 1766312000000,
  "agree_count": 2,
  "disagree_count": 0,
  "my_vote": "AGREE",
  "comments": [
    {
      "id": "com_...",
      "report_id": "rep_...",
      "author_id": "usr_2",
      "author_name": "Siti Rahma",
      "text": "Benar, tadi pagi hampir ada motor terperosok.",
      "photo_url": "/uploads/2026/12/bukti1.jpg",
      "created_at_millis": 1766315600000
    }
  ],
  "completion_proof": {
    "completed_by_user_id": "usr_1",
    "completed_by_name": "Budi Santoso",
    "note": "Lubang sudah ditambal aspal baru.",
    "photo_url": "/uploads/2026/12/selesai.jpg",
    "completed_at_millis": 1766319000000
  }
}
```
(`completion_proof` is `null` if report is not yet completed.)

---

#### `POST /api/reports` (Auth Required)
Creates a new public infrastructure report. **Must enforce Same-Location Rate Limit.**

**Request:**
```json
{
  "title": "Jalan Berlubang di Depan Pasar",
  "description": "Lubang lebar 1 meter membahayakan pengendara.",
  "category": "JALAN_RUSAK",
  "photo_url": "/uploads/2026/12/abc.jpg",
  "latitude": -6.1866,
  "longitude": 106.8236,
  "address": "Jl. M.H. Thamrin No. 14"
}
```
Validation:
- `title`, `description`, `address` non-empty
- `category` must be one of the 5 allowed enum values
- `latitude` in `[-90, 90]`, `longitude` in `[-180, 180]`
- `photo_url` optional (nullable string)

**Same-Location Rate Limit Rule (Server-Side):**
1. Query all reports where `status != 'SELESAI'` AND `created_at > (now_ms - RATE_LIMIT_COOLDOWN_HOURS * 3600 * 1000)`.
2. Compute Haversine distance in meters between `(req.latitude, req.longitude)` and each candidate `(r.latitude, r.longitude)`.
3. If any report has `distance <= RATE_LIMIT_RADIUS_METERS` (default `100.0` meters), reject with **`429 Too Many Requests`**:
   ```json
   {
     "error": "RATE_LIMITED",
     "message": "Sudah ada laporan aktif di lokasi yang sama dalam 24 jam terakhir.",
     "distance_meters": 15,
     "cooldown_hours": 24,
     "existing_report": {
       "id": "rep_1",
       "title": "Jalan Berlubang Parah di Jl. M.H. Thamrin",
       "status": "MENUNGGU",
       "address": "Jl. M.H. Thamrin No. 12, Jakarta Pusat"
     }
   }
   ```
4. Otherwise insert the report (and automatically insert an initial `AGREE` vote for the author in `report_votes` inside the same transaction).

**Response `201 Created`:** Full Report Detail JSON object.

---

#### `POST /api/reports/{id}/vote` (Auth Required)
Toggles or switches the caller's vote (`AGREE` / `DISAGREE`).
- If caller already voted the **same** `vote_type` -> delete vote (`my_vote` becomes `null`).
- If caller had no vote or voted the opposite -> upsert `vote_type`.

**Request:**
```json
{
  "vote_type": "AGREE"
}
```

**Response `200 OK`:**
```json
{
  "report_id": "rep_...",
  "agree_count": 3,
  "disagree_count": 0,
  "my_vote": "AGREE"
}
```

---

#### `POST /api/reports/{id}/comments` (Auth Required)
Adds a comment and/or additional photo evidence to a report.

**Request:**
```json
{
  "text": "Kondisi makin parah setelah hujan semalam.",
  "photo_url": "/uploads/2026/12/bukti2.jpg"
}
```
Validation: At least one of `text` (non-blank) or `photo_url` (non-blank) must be provided. If `text` is empty and `photo_url` is set, default `text` to `"(Melampirkan foto bukti tambahan)"`.

**Response `201 Created`:**
```json
{
  "id": "com_...",
  "report_id": "rep_...",
  "author_id": "usr_...",
  "author_name": "Budi Santoso",
  "text": "Kondisi makin parah setelah hujan semalam.",
  "photo_url": "/uploads/2026/12/bukti2.jpg",
  "created_at_millis": 1766320100000
}
```

---

#### `POST /api/reports/{id}/complete` (Auth Required)
Allows a user (or admin) to mark an active report as `SELESAI` and attach completion proof (**Bukti Penyelesaian**).

**Request:**
```json
{
  "note": "Sudah ditambal oleh dinas PU pagi ini.",
  "photo_url": "/uploads/2026/12/selesai.jpg"
}
```
Business rules:
- Reject with `409 ALREADY_COMPLETED` if report already has `status == 'SELESAI'`.
- In a single DB transaction: insert into `completion_proofs` AND update `reports.status = 'SELESAI'`, `updated_at = now_ms`.

**Response `200 OK`:** Updated Full Report Detail JSON object.

---

### 5.5 Admin Moderation Endpoints (Require `role == "ADMIN"`)

#### `PATCH /api/admin/reports/{id}/status`
Updates report status (e.g., `MENUNGGU` -> `DIPROSES`).

**Request:**
```json
{
  "status": "DIPROSES"
}
```

**Response `200 OK`:**
```json
{
  "id": "rep_...",
  "status": "DIPROSES"
}
```

---

#### `GET /api/admin/users`
Returns all registered users ordered by `created_at DESC` (excluding `password_hash`).

**Response `200 OK`:**
```json
{
  "users": [
    {
      "id": "usr_...",
      "name": "Budi Santoso",
      "email": "budi@lapor.id",
      "role": "USER",
      "is_banned": false,
      "ban_reason": null,
      "created_at_millis": 1766300000000
    }
  ]
}
```

---

#### `POST /api/admin/users/{id}/ban`
Bans a user with a reason and immediately invalidates all of their active sessions.

**Request:**
```json
{
  "reason": "Mengirim laporan palsu dan komentar tidak pantas."
}
```
Rules:
- Reject with `400 CANNOT_MODIFY_ADMIN` if target user has `role == 'ADMIN'`.
- If `reason` is empty, default to `"Melanggar aturan penggunaan aplikasi."`.
- In one transaction: set `is_banned = 1`, `ban_reason`, `banned_at = now_ms`, and `DELETE FROM user_sessions WHERE user_id = ?`.

**Response `200 OK`:** Updated user object (without `password_hash`).

---

#### `POST /api/admin/users/{id}/unban`
Unbans a user (`is_banned = 0`, `ban_reason = NULL`, `banned_at = NULL`).

**Response `200 OK`:** Updated user object.

---

#### `DELETE /api/admin/users/{id}`
Permanently deletes a user account and revokes all sessions.
- Reject with `400 CANNOT_MODIFY_ADMIN` if target user has `role == 'ADMIN'`.
- `user_sessions` and `report_votes` cascade-delete; existing reports/comments keep `author_name` snapshot with `author_id = NULL`.

**Response `200 OK`:**
```json
{
  "message": "Akun user berhasil dihapus."
}
```

---

#### `GET /api/admin/comments`
Lists all comments across all reports (ordered by `created_at DESC`) for the Admin Moderation screen.

**Response `200 OK`:**
```json
{
  "comments": [
    {
      "id": "com_...",
      "report_id": "rep_...",
      "report_title": "Jalan Berlubang Parah di Jl. M.H. Thamrin",
      "author_id": "usr_3",
      "author_name": "Akun Pelanggar",
      "text": "Komentar tidak pantas...",
      "photo_url": null,
      "created_at_millis": 1766318000000
    }
  ]
}
```

---

#### `DELETE /api/admin/reports/{reportId}/comments/{commentId}`
Deletes an inappropriate comment (and optionally removes its orphaned photo file if no longer referenced).

**Response `200 OK`:**
```json
{
  "message": "Komentar berhasil dihapus."
}
```

---

## 6. Verification Checklist for Backend Implementation

Before marking the backend complete, verify all flows with automated Go `httptest` tests or `curl`:

1. **Auth & Banned Flow:**
   - Register a new user -> `201` with `token`.
   - Login as seeded admin -> `200` with `role: "ADMIN"`.
   - Admin bans the new user with a custom `reason` -> `200`.
   - Old token of banned user immediately gets `403 ACCOUNT_BANNED` on `GET /api/auth/me`.
   - Banned user attempts `POST /api/auth/login` -> `403 ACCOUNT_BANNED` containing exact `ban_reason`.
   - Admin unbans user -> login succeeds (`200`).
   - Admin deletes user -> login fails (`401`).
   - Admin attempting to ban/delete an admin returns `400 CANNOT_MODIFY_ADMIN`.
2. **Photo Upload & Serving:**
   - Upload a valid `.jpg`/`.png` to `POST /api/uploads` -> `201` with `photo_url`.
   - `GET <photo_url>` returns `200` with matching `Content-Type` and image bytes.
   - Upload a `.txt` renamed to `.jpg` -> rejected `400 INVALID_FILE_TYPE`.
   - Upload a file > `MAX_UPLOAD_MB` -> rejected `413 FILE_TOO_LARGE`.
3. **Reports, Voting, Rate Limit & Completion:**
   - Submit report with `photo_url` and coordinates -> `201`.
   - Submit second report within `100m` within `24h` -> `429 RATE_LIMITED` with `existing_report` & `distance_meters`.
   - Toggle `AGREE` -> `DISAGREE` -> `DISAGREE` (unvote) on `POST /api/reports/{id}/vote` -> accurate counts.
   - Add comment with `photo_url` -> appears in `GET /api/reports/{id}`.
   - Admin deletes comment via `DELETE /api/admin/reports/{reportId}/comments/{commentId}` -> removed.
   - Non-admin calling any `/api/admin/*` route -> `403 FORBIDDEN`.
   - Complete report with `note` & `photo_url` -> status becomes `SELESAI`, `completion_proof` returned, and submitting a new report at the same location is now allowed again.
4. **Android Connectivity Check:**
   - Ensure server binds to `0.0.0.0:<PORT>` (not only `127.0.0.1`) so Android devices on LAN / emulator (`http://10.0.2.2:<PORT>`) can connect cleanly.
   - Note for Android: if using plain HTTP in local/dev testing, enable `android:usesCleartextTraffic="true"` (or put Caddy/Nginx with HTTPS in front).
