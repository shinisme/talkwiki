> 📋 **채점 가이드: [GRADING.md](GRADING.md)** — 공지 요구사항(A~G) ↔ 파일·라인·테스트 결과 대응표 · 설계: [docs/TalkWiki_design.md](docs/TalkWiki_design.md) · 검증 보고서: [docs/verification-report.md](docs/verification-report.md) · 📄 **최종 보고서: [docs/TalkWiki_report.pdf](docs/TalkWiki_report.pdf)** ([.tex 원본](docs/TalkWiki_report.tex)) · 최종 제출 마감 2026-12-20(일) 23:59

<div align="center">

# 💬 TalkWiki

**단톡방 카톡 대화를 위키로 — PostgreSQL 트랜잭션·동시성 텀프로젝트**

TalkWiki는 회비와 시험 범위가 단톡방 대화에 묻혀 같은 질문이 반복되는 문제를 해결하려는 프로젝트다. 카카오톡 검색은 원문을 찾기 쉽고 공지는 중요 정보를 눈에 띄게 공유할 수 있다. 수동 위키·노션은 주제별 정리와 공동 편집에 편하지만, 대화 내용과 출처를 직접 옮겨야 한다. TalkWiki는 카카오톡에서 내보낸 대화를 가져와 위키 문서에 근거 메시지를 연결하고, 방 멤버와 친구 관계에 따른 공개 범위와 문서 버전을 관리한다.

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Thymeleaf](https://img.shields.io/badge/Thymeleaf-3-005F0F?logo=thymeleaf&logoColor=white)
<br>
![e2e 53/53](https://img.shields.io/badge/e2e-53%2F53%20passed-brightgreen)
![concurrency 17/17](https://img.shields.io/badge/concurrency-17%2F17%20passed-brightgreen)
![integrity 19/19](https://img.shields.io/badge/integrity-19%2F19%20passed-brightgreen)

<img src="docs/images/demo.gif" alt="동시 수정 충돌과 가져오기 중단 롤백 시연 — 왼쪽 브라우저, 오른쪽 서버 psql 터미널" width="860">

<sub>동시 수정 충돌 + 가져오기 중단 롤백 — 왼쪽 브라우저, 오른쪽 서버 psql 터미널</sub>

▶️ [**시연 동영상 (123초, Google Drive)**](https://drive.google.com/file/d/1dFn5n86lOLqdwFJ47GOlW6koYmzfcnue/view?usp=sharing) · [**최종 보고서 PDF**](docs/TalkWiki_report.pdf) · [**발표자료 PDF**](slides/TalkWiki_slides.pdf) · [**발표 대본**](docs/TalkWiki_발표_상세대본.md)

🌐 **라이브: <http://203.252.136.17:60418>** (테스트 계정 `seungyeon` / `password1`)

</div>

데이터베이스체제(경민기 교수님) 1인 텀프로젝트 · 신승연 · 시연 대본 [`docs/demo-script.md`](docs/demo-script.md) · 테스트 결과 [`tests/results/`](tests/results/) · 검증 보고서 [`docs/verification-report.md`](docs/verification-report.md)

## 📦 최종 제출물 (12/18 공지 기준)

| 공지 항목 | 이 저장소의 파일 |
|---|---|
| 주제·주요 기능 | TalkWiki: 카카오톡에서 내보낸 단톡방 대화를 가져와 검색하고, 원문 메시지를 근거로 연결한 위키 문서를 공개 범위·버전과 함께 관리한다. 동시 수정 충돌, 가져오기 롤백, 권한 검사를 PostgreSQL 제약조건·트랜잭션·인덱스로 처리한다. |
| 실행 환경 | PostgreSQL 16 · Java 21 · Spring Boot 3.5 (Spring JDBC, Thymeleaf) · Gradle Wrapper |
| 문서 3종 | [`docs/TalkWiki_user-scenario.md`](docs/TalkWiki_user-scenario.md) (+ [`docs/images/`](docs/images/)) · [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) · [`docs/TalkWiki_spec.xlsx`](docs/TalkWiki_spec.xlsx) (Test 시트 실제 결과·통과 여부 기입) |
| 최종 보고서 | [`docs/TalkWiki_report.tex`](docs/TalkWiki_report.tex) · [`docs/TalkWiki_report.pdf`](docs/TalkWiki_report.pdf) — XeLaTeX, 그림은 `docs/images/`·`docs/TalkWiki_erd.pdf` (docs/ 폴더에서 `xelatex TalkWiki_report.tex` 두 번) |
| SQL | [`db/schema.sql`](db/schema.sql) (테이블·제약조건·인덱스) · [`db/seed.sql`](db/seed.sql) (가짜 데이터만) |
| 소스 | [`src/`](src/) · 라이브러리 목록 [`build.gradle`](build.gradle) |
| 발표자료 | [`slides/TalkWiki_slides.pdf`](slides/TalkWiki_slides.pdf) |
| 접속 정보 형식 | [`.env.example`](.env.example) (비밀번호 비움, `.env`는 `.gitignore`) |
| 시연 동영상 | [Google Drive 링크](https://drive.google.com/file/d/1dFn5n86lOLqdwFJ47GOlW6koYmzfcnue/view?usp=sharing) |

## ▶️ 실행 절차 (복사해서 그대로 실행)

```bash
# 0) 준비 (macOS 예시) — Java 21, PostgreSQL 16
brew install openjdk@21 postgresql@16 && brew services start postgresql@16
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:/opt/homebrew/opt/postgresql@16/bin:$PATH"

# 1) 스키마 생성
createdb talkwiki
psql -d talkwiki -f db/schema.sql

# 2) 초기 데이터 입력 (가짜 데이터: 사용자 5, 방 2, 메시지 22,000)
psql -d talkwiki -f db/seed.sql

# 3) 접속 정보 설정 (.env는 커밋하지 않음)
cp .env.example .env
#    .env의 DB_URL / DB_USER / DB_PASSWORD를 내 DB에 맞게 수정
#    로컬 예: DB_URL=jdbc:postgresql://localhost:5432/talkwiki  DB_USER=$USER  DB_PASSWORD=
set -a; source .env; set +a

# 4) 프로그램 실행 → http://localhost:8080 (PORT 값)
./gradlew bootRun
```

테스트 계정(모두 가짜): `seungyeon` `minji` `doyoon` `hajun` `seoa` / 비밀번호 `password1` · DB를 처음 상태로 되돌리기: `bash tests/reset_db.sh`

## 🎬 시연 상황별 실행 방법

| 상황 | 화면에서 | 자동 확인 스크립트 (앱 실행 중) |
|---|---|---|
| 정상 실행과 결과 검증 | `seungyeon` 로그인 → 방 1 → `tests/KakaoTalk_정통24_1130.txt` 가져오기 → 기간·키워드 검색 → 메시지 골라 문서 작성 → `psql -d talkwiki -c "SELECT status, imported_count FROM import_job ORDER BY job_id DESC LIMIT 1;"` 로 저장 건수 확인, 통계 화면 합계 일치 확인 | `bash tests/e2e.sh` |
| 동시 트랜잭션 | 브라우저 두 개(일반 창 `minji`, 시크릿 창 `doyoon`)로 같은 문서 수정 화면을 열고 차례로 저장 → 두 번째는 충돌 화면, 합쳐서 다시 저장 | `bash tests/concurrency.sh` (TEST-01 psql 두 세션, TEST-04 동시 업로드, TEST-11 교착) |
| 잘못된 입력 | `tests/broken_1503.txt` 가져오기 → 1503번째 줄 오류, 메시지 0건 / 같은 파일 다시 올리기 / 로그인 아이디 `' OR '1'='1` | `bash tests/e2e.sh`, `bash tests/integrity.sh` |
| 실행 중 중단과 롤백 | 앱을 `IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun` 으로 실행 → `tests/big_50000.txt` 가져오는 도중 다른 터미널에서 `psql -d talkwiki -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname='talkwiki' AND query LIKE 'INSERT INTO chat_message%';"` → 메시지 0건, 다시 올리면 정상 | `IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun` 후 `bash tests/concurrency.sh` (TEST-03) |

자세한 대본과 확인 SQL: [`docs/demo-script.md`](docs/demo-script.md) · 시연 동영상: [Google Drive](https://drive.google.com/file/d/1dFn5n86lOLqdwFJ47GOlW6koYmzfcnue/view?usp=sharing)

## 📸 주요 화면

| | |
|:---:|:---:|
| <img src="docs/images/login.png" width="420"><br>**로그인** — 회원가입·BCrypt 로그인 | <img src="docs/images/rooms.png" width="420"><br>**방 목록** — 방 만들기·초대 코드로 참여 |
| <img src="docs/images/room.png" width="420"><br>**카톡 가져오기** — txt 한 파일 = 한 트랜잭션 | <img src="docs/images/search.png" width="420"><br>**검색** — 기간 + 키워드(pg_trgm) + 정렬 + 20건씩 페이지 이동 (화면은 3건만 보이게 자름) |
| <img src="docs/images/page.png" width="420"><br>**문서 만들기** — 공개 범위 + 근거 메시지 연결 | <img src="docs/images/conflict.png" width="420"><br>**충돌 화면** — `version` 불일치 → 409, 내 글 보존 |
| <img src="docs/images/history.png" width="420"><br>**수정 이력** — 합쳐서 다시 저장 → v4, 이력 v1~v4 | <img src="docs/images/broken.png" width="420"><br>**잘못된 파일** — 1,503번째 줄 오류 → 전체 롤백 |
| <img src="docs/images/rollback.png" width="420"><br>**중단 롤백** — 가져오는 중 연결 끊김 → 0건 저장 | <img src="docs/images/stats.png" width="420"><br>**통계** — REPEATABLE READ 한 스냅샷 |

## 🗄️ 왜 DB인가

- 여러 멤버가 **같은 문서를 동시에** 고치고, 2만 줄짜리 대화를 **한 번에** 넣는다 → 잃어버리는 수정·반쯤 들어간 데이터가 없어야 한다.
- 누가 어떤 문서를 볼 수 있는지(나만/친구/방 전체)는 **SQL 한 번**으로 정해야 빠지는 경우가 없다.
- 그래서 규칙은 앱 if문이 아니라 **제약조건·트랜잭션·인덱스**로 DB에 둔다.

| 기술 포인트 | 어떻게 | 확인 |
|---|---|---|
| 🔒 **낙관적 잠금** | `UPDATE wiki_page … WHERE page_id=? AND version=?` → 0행이면 충돌(409), 최신 글과 내 글을 나란히 | TEST-01, 시연 ② |
| 📦 **단일 트랜잭션 + `REQUIRES_NEW`** | 가져오기 전체가 한 트랜잭션. 한 줄이라도 틀리면 전부 ROLLBACK, 실패 기록만 별도 트랜잭션으로 남김 | TEST-02·03, 시연 ③④ |
| 🛡️ **SQL 안의 권한 검사** | 방 멤버 JOIN + 공개 범위 + 친구 `EXISTS`를 QRY-14/17 SQL 안에서 처리. 볼 수 없는 문서는 404로 숨김 | SC-04, TEST-05 |
| 📊 **`REPEATABLE READ` 통계** | 읽기 전용 트랜잭션 하나에서 두 집계 → 합계가 항상 일치 | TEST-10 |
| 🚫 **부분 UNIQUE 인덱스** | `(room_id, file_hash) WHERE status <> 'FAILED'` → 같은 파일 두 번 가져오기 차단(23505 / 55P03) | TEST-04 |
| 🔁 **교착 상태 처리** | 쓰기 순서 고정(`wiki_page → page_revision → page_source`) + 40P01·40001이면 `TxRetry`가 트랜잭션 전체 재시도 | TEST-11 |
| 🔢 **정렬 + 페이지네이션** | 최신순/오래된순/보낸 사람순(허용 목록 enum) + `LIMIT 20 OFFSET …`, 전체 건수(QRY-33)와 한 쪽(QRY-22)을 REPEATABLE READ 한 스냅샷에서 | TEST-12 |
| ⚡ **인덱스 8.6배** | `(room_id, sent_at)` 인덱스: 검색 1쪽 18.98 ms → 2.21 ms (실습 서버 PostgreSQL 16.14, 가짜 20만 건 추가, 5회 평균, 버퍼 8,341 → 29). 로컬은 12.69 → 0.61 ms(20.9배) | TEST-06 |

## 🧩 ERD

`db/schema.sql` 기준 테이블 9개, 관계 16개. 선 끝 `||` 정확히 1 · `o{` 0..N · `|{` 1..N. 인쇄용 ERD v3(관계별 카디널리티·선택성 표, 관계 스키마 포함): [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) · 함수 종속·3NF·데이터 사전: [`docs/TalkWiki_design.md`](docs/TalkWiki_design.md)

```mermaid
erDiagram
    users ||--o{ chat_room : "R1 created_by (1 : 0..N)"
    chat_room ||--|{ room_member : "R2 room_id (1 : 1..N)"
    users ||--o{ room_member : "R3 user_id (1 : 0..N)"
    users ||--o{ friendship : "R4·R5·R6 user_a_id / user_b_id / requested_by (1 : 0..N)"
    chat_room ||--o{ import_job : "R7 room_id (1 : 0..N)"
    users ||--o{ import_job : "R8 uploaded_by (1 : 0..N)"
    import_job ||--o{ chat_message : "R9 (job_id, room_id) (1 : 0..N)"
    chat_room ||--o{ wiki_page : "R10 room_id (1 : 0..N)"
    users ||--o{ wiki_page : "R11 author_id (1 : 0..N)"
    wiki_page ||--|{ page_revision : "R12 page_id (1 : 1..N)"
    users ||--o{ page_revision : "R13 editor_id (1 : 0..N)"
    wiki_page ||--o{ page_source : "R14 page_id (1 : 0..N)"
    chat_message ||--o{ page_source : "R15 message_id (1 : 0..N)"
    users ||--o{ page_source : "R16 added_by (1 : 0..N)"
    users {
        BIGSERIAL user_id PK
        VARCHAR30 login_id UK "NN"
        VARCHAR100 password_hash "NN BCrypt"
        VARCHAR30 display_name "NN"
        TIMESTAMPTZ created_at "NN"
    }
    friendship {
        BIGINT user_a_id PK,FK "a < b"
        BIGINT user_b_id PK,FK
        BIGINT requested_by FK "NN a or b"
        VARCHAR10 status "NN PENDING/ACCEPTED"
        TIMESTAMPTZ created_at "NN"
        TIMESTAMPTZ accepted_at "NULL"
    }
    chat_room {
        BIGSERIAL room_id PK
        VARCHAR50 name "NN"
        CHAR8 invite_code UK "NN"
        BIGINT created_by FK "NN"
        TIMESTAMPTZ created_at "NN"
    }
    room_member {
        BIGSERIAL member_id PK
        BIGINT room_id FK,UK "NN UK(room,user) UK(room,kakao)"
        BIGINT user_id FK,UK "NN"
        VARCHAR10 role "NN OWNER/MEMBER"
        VARCHAR30 kakao_name UK "NULL"
        TIMESTAMPTZ joined_at "NN"
    }
    import_job {
        BIGSERIAL job_id PK,UK "UK(job_id,room_id)"
        BIGINT room_id FK,UK "NN"
        BIGINT uploaded_by FK "NN"
        VARCHAR200 file_name "NN"
        CHAR64 file_hash UK "NN partial UK(room,hash) not FAILED"
        VARCHAR10 status "NN RUNNING/DONE/FAILED"
        INT total_lines "NULL"
        INT imported_count "NULL, DONE→NN"
        VARCHAR500 error_message "NULL, FAILED→NN"
        TIMESTAMPTZ started_at "NN"
        TIMESTAMPTZ finished_at "NULL"
    }
    chat_message {
        BIGSERIAL message_id PK
        BIGINT room_id FK "NN composite FK, denormalized"
        BIGINT job_id FK,UK "NN UK(job_id,line_no)"
        INT line_no UK "NN > 0"
        TIMESTAMPTZ sent_at "NN"
        VARCHAR30 sender_name "NN"
        TEXT content "NN <= 10000"
    }
    wiki_page {
        BIGSERIAL page_id PK
        BIGINT room_id FK,UK "NN UK(room_id,title)"
        VARCHAR100 title UK "NN"
        BIGINT author_id FK "NN"
        VARCHAR10 visibility "NN PRIVATE/FRIENDS/ROOM"
        INT version "NN >= 1 optimistic lock"
        TIMESTAMPTZ created_at "NN"
    }
    page_revision {
        BIGSERIAL revision_id PK
        BIGINT page_id FK,UK "NN UK(page_id,version)"
        INT version UK "NN >= 1"
        TEXT content "NN <= 50000"
        BIGINT editor_id FK "NN"
        VARCHAR200 edit_summary "NULL"
        TIMESTAMPTZ created_at "NN"
    }
    page_source {
        BIGINT page_id PK,FK
        BIGINT message_id PK,FK
        BIGINT added_by FK "NN"
        TIMESTAMPTZ added_at "NN"
    }
```

## ✅ 테스트 결과

| 묶음 | 내용 | 로컬 | 실습 서버 최종 (12/17) |
|---|---|:---:|:---:|
| `tests/e2e.sh` | 시나리오 SC-01~04, 입력 검증·권한·중복·인젝션, 정렬·페이지(TEST-12) | **53/53** (12/17) | **53/53** |
| `tests/concurrency.sh` | psql 두 세션 동시 수정, 같은 파일 동시 업로드, 가져오기 중 연결 끊기, 교착 상태(TEST-11) | **11/11** (12/13, 교착 추가 전) | **17/17** |
| `tests/integrity.sh` | 중복 키·없는 FK·허용되지 않는 값 → SQLSTATE 23505/23503/23514/23502, 불변식 6개 | **19/19** (12/17) | **19/19** |
| `./gradlew test` | `TxRetryTest`: 40P01·40001 재시도, 다른 오류는 재시도 안 함 | **4/4** | — |
| `tests/bench_index.sh` | 인덱스 전후 `EXPLAIN ANALYZE` 5회 평균 (+20만 건) | 20.9배 | 8.6배 |

## 🛠️ 기술 스택

- Java 21 · Spring Boot 3.5 · Spring JDBC(`JdbcTemplate`/`NamedParameterJdbcTemplate`, 모든 SQL 직접 작성, JPA 없음) · Thymeleaf · BCrypt(spring-security-crypto)
- PostgreSQL 16 (확장 `pg_trgm`, seed에서만 `pgcrypto`)

---

<details>
<summary><b>▶️ 실행 (재현 절차, TEST-10)</b></summary>

```bash
# 0) 설치 (macOS)
brew install openjdk@21 postgresql@16 && brew services start postgresql@16
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:/opt/homebrew/opt/postgresql@16/bin:$PATH"

# 1) 스키마 + 초기 데이터 (빈 DB에서 다시 만들기)
bash tests/reset_db.sh            # = dropdb → createdb → db/schema.sql → db/seed.sql

# 2) 앱 실행 → http://localhost:8080
./gradlew bootRun
```

테스트 계정(모두 가짜): `seungyeon` `minji` `doyoon` `hajun` `seoa` / 비밀번호 `password1`

| 환경변수 | 기본값 | 설명 |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/talkwiki` | 실습 서버(서버 안): `jdbc:postgresql://127.0.0.1:5433/<서버 아이디>` |
| `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` | `5` (application.yml) | 공지: 학생당 DB 연결 5개 이하 |
| `DB_USER` / `DB_PASSWORD` | OS 사용자 / 없음 | |
| `PORT` | `8080` | 실습 서버는 60000~60999 중 하나 |
| `IMPORT_BATCH_DELAY_MS` | `0` | 시연용. 가져오기 1,000건마다 쉬는 시간(ms). 중단·동시 업로드 시연 때 `300` |

</details>

<details>
<summary><b>☁️ 실습 서버 배포 (203.252.136.17)</b></summary>

서버에는 Java가 없어서 홈 폴더에 JRE 21을 풀어 쓰고, jar를 `nohup`으로 띄운다. DB 비밀번호는 코드·깃에 넣지 않고 서버의 `~/talkwiki/server.env`(권한 600)에만 둔다.

```bash
./gradlew bootJar -x test
scp -P 22222 build/libs/talkwiki-0.1.0.jar db/schema.sql db/seed.sql shinisme@203.252.136.17:talkwiki/
ssh -p 22222 shinisme@203.252.136.17
  # 최초 1회: JRE 21
  curl -sL -o jre.tgz "https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jre/hotspot/normal/eclipse"
  mkdir -p ~/jre21 && tar xzf jre.tgz -C ~/jre21 --strip-components=1
  # ~/talkwiki/server.env (커밋 금지)
  #   DB_URL=jdbc:postgresql://127.0.0.1:5433/shinisme   (공지 12/16: 서버 안에서는 5433)
  #   DB_USER=shinisme
  #   DB_PASSWORD=...             (공지대로 초기 비밀번호 변경함)
  #   SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=5
  #   PORT=60418                  (60000~60999 중 빈 번호)
  #   IMPORT_BATCH_DELAY_MS=300   (시연용 느린 가져오기)
  bash ~/talkwiki/reset.sh        # schema.sql → seed.sql
  bash ~/talkwiki/run.sh          # nohup java -jar … (재시작도 같은 명령, 중지는 run.sh stop)
```

- DB 접속: 서버 안의 앱은 공지(12/16)대로 `127.0.0.1:5433`, 서버 밖(맥의 테스트 스크립트)에서는 `203.252.136.17:15433`.
- 연결 풀 최대 5개(공지: 연결 5개 이하). 실측 앱 연결 5개.
- 자동 재시작: crontab에 `*/5 * * * *` `/login` 헬스체크 → 응답 없으면 `run.sh`, `@reboot` 때도 `run.sh` (로그 `~/talkwiki/watchdog.log`).
- 서버 대상 테스트: `PGPASSWORD="$(cat <비밀번호 파일>)" BASE=http://203.252.136.17:60418 DB="host=203.252.136.17 port=15433 user=shinisme dbname=shinisme" DBNAME=shinisme bash tests/e2e.sh` (비밀번호는 파일에서 읽고 출력·커밋하지 않음)

</details>

<details>
<summary><b>🖥️ 실습 서버 접속 — week16 방식 (tabularasa 별칭 · 127.0.0.1:5433 · SSH 터널)</b></summary>

강의 저장소 `Codes/week16`(VS Code 원격 개발과 PostgreSQL)과 같은 방식으로 접속한다. 비밀번호는 어디에도 적지 않는다(서버는 `~/.pgpass` 권한 600, 앱은 `server.env` 권한 600).

```bash
# 1) 내 PC ~/.ssh/config — 별칭 tabularasa (VS Code Remote-SSH도 이 별칭으로 접속)
Host tabularasa
    HostName 203.252.136.17
    Port 22222
    User shinisme

# 2) 서버 안: 강의 저장소 week16 실습과 같은 DB 접속 (서버 안 프로그램은 127.0.0.1:5433)
ssh tabularasa
cd ~/2026_DatabaseSystem/Codes/week16
psql -h 127.0.0.1 -p 5433 -f sql/01_hello.sql        # ~/.pgpass(600)로 비밀번호 입력 없이
source .venv/bin/activate && python …                 # (선택) psycopg → [('hello',)]
# TalkWiki 앱도 같은 주소: DB_URL=jdbc:postgresql://127.0.0.1:5433/shinisme (server.env)

# 3) 내 PC에서 DB를 직접 볼 때: SSH 터널 (DBeaver·psql·tests/*.sh)
ssh -N -L 15433:127.0.0.1:5433 tabularasa             # 터널을 연 채로 다른 터미널에서
psql -h 127.0.0.1 -p 15433 -U shinisme -d shinisme
DB="host=127.0.0.1 port=15433 user=shinisme dbname=shinisme" bash tests/integrity.sh
```

- 2026-12-17 확인: `~/.ssh/config`의 `tabularasa`로 접속, VS Code Remote-SSH 연결, 서버 `~/2026_DatabaseSystem/Codes/week16` clone, `psql -h 127.0.0.1 -p 5433`에서 `01_hello.sql` 실행, `.venv` + psycopg → `[('hello',)]`, 서버 `~/.pgpass` 권한 600, 터널 `15433 → 127.0.0.1:5433`으로 `chat_message` 22,000행 조회.
- 터널 없이 외부 포트로도 접속할 수 있다(`203.252.136.17:15433`, 공지 12/16). 테스트 스크립트 예시는 위 "실습 서버 배포" 참고.
- 쓰지 않는 DBeaver 연결·SQL 편집기는 닫는다(공지: 학생당 연결 5개 이하, 앱 풀 5개).

</details>

<details>
<summary><b>🎬 시연 장면 (자세한 대본·확인 SQL: docs/demo-script.md)</b></summary>

| 장면 | 보여 주는 것 | DB 근거 |
|---|---|---|
| 1. 정상 | 카톡 txt 가져오기 → 기간·키워드 검색 → 근거 메시지로 문서 작성 → 다른 멤버 화면에 보임, 비멤버는 403/404 | import_job DONE 개수 = 들어간 행 수, 권한은 SQL(QRY-14/17) |
| 2. 동시 수정 충돌 | 민지·도윤이 같은 문서 v2를 동시에 수정 → 민지 v3 성공, 도윤은 충돌 화면(내 글 보존) → 합쳐서 v4 | `UPDATE … WHERE version=?` 0행 = 충돌, 이력 중복 없음 |
| 3. 잘못된 입력 | 1503번째 줄 깨진 파일, 같은 파일 재업로드, 없는 초대 코드, SQL 인젝션 로그인, 중복 아이디 | 전체 ROLLBACK + FAILED만 REQUIRES_NEW 기록, CHECK·UNIQUE·FK |
| 4. 중단 롤백 | 5만 줄 가져오기 도중 `pg_terminate_backend` → 메시지 0건 저장, 다시 올리면 정상 | 커밋 전 연결 끊김 → 자동 ROLLBACK, RUNNING 작업 안 남음 |

</details>

<details>
<summary><b>🧪 테스트 실행 방법 (spec.xlsx Test 시트)</b></summary>

```bash
python3 tests/make_samples.py     # 가짜 카톡 파일 3개 생성 (이미 들어 있음)
bash tests/reset_db.sh
bash tests/e2e.sh                 # 앱 실행 중. SC-01~04, TEST-01·02·04·05·07·08·09·10·12 (53개 확인)
IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun   # 앱을 느린 가져오기 모드로 다시 실행한 뒤
bash tests/concurrency.sh         # TEST-01(psql 두 세션), TEST-04(동시 업로드), TEST-03(연결 끊기), TEST-11(교착) (17개 확인)
bash tests/integrity.sh            # 무결성 위반 13개 + 불변식 6개 (BEGIN … ROLLBACK, DB 변화 없음)
./gradlew test                    # TxRetryTest (DB 없이)
# 결과: tests/results/test-run-2026-12-17-server.txt(실습 서버 최종: e2e 53/53, 동시성 17/17, 무결성 19/19)
#       test-run-2026-12-13.txt(로컬), test-run-2026-12-16-server.txt(서버, 교착 테스트 추가 전)
bash tests/bench_index.sh         # TEST-06 인덱스 전후 EXPLAIN ANALYZE 5회 평균 (DB는 바뀌지 않음)
EXTRA=200000 bash tests/bench_index.sh   # 가짜 20만 건을 더 넣은 상태로 비교(역시 롤백)
```

| 파일 | 용도 |
|---|---|
| `tests/KakaoTalk_정통24_1130.txt` | 1,250줄 정상 파일 (SC-01) |
| `tests/broken_1503.txt` | 1503번째 줄 시간이 `오후 25:61` (SC-03(a), TEST-02) |
| `tests/big_50000.txt` | 5만 줄 (SC-03(b), TEST-03) |

</details>

<details>
<summary><b>📁 구조 — spec.xlsx ID와 코드 위치 · 트랜잭션 처리 핵심</b></summary>

| 기능 | 함수 (FUNC) | 질의 (QRY) | 소스 |
|---|---|---|---|
| FEAT-01 회원가입·로그인 | 01 signUp, 02 login | 01, 02 | `user/UserService`, `UserRepository` |
| FEAT-02 방 만들기·참여 | 03 createRoom, 04 joinByInviteCode | 03~06, 21 | `room/RoomService`, `RoomRepository` |
| FEAT-03 대화 가져오기 | 05 importChat, 06 recordImportFailure | 07~10, 21 | `imports/ImportService`, `ImportRepository`, `KakaoParser` |
| FEAT-04 문서 작성 | 07 createPage | 11~13, 21 | `wiki/WikiService`, `WikiRepository` |
| FEAT-05 수정·이력 | 08 updatePage, 09 listRevisions | 12, 14~16 | 〃 |
| FEAT-06 조회·공개 범위 | 10 getPage, 11 listVisiblePages, 12 changeVisibility | 14, 17, 18, 21 | 〃 |
| FEAT-07 친구 | 13 requestFriend, 14 acceptFriend | 19, 20 | `friend/FriendService` |
| FEAT-08 메시지 검색·정렬·페이지 | 15 searchMessages | 21, 33, 22 | `search/SearchService` |
| FEAT-09 방 통계 | 16 roomStats | 21, 23, 24 | `stats/StatsService` |

SQL 위에는 모두 `/** QRY-xx … */` 주석이 있다. spec에 없는 질의는 `[추가 질의]`로 표시했다(내 방 목록, 친구 목록, 아이디로 사용자 찾기, 근거 메시지 표시, 최근 가져오기 기록, 방 이름) — v2 spec Query 시트에 QRY-25 ~ QRY-32로 추가함. v3에서 검색 전체 건수 QRY-33 추가.

### 트랜잭션 처리 핵심

- **가져오기**(`ImportService.doImport`, `@Transactional`): `SET LOCAL lock_timeout='5s'` → QRY-21 → QRY-07(RUNNING) → 파싱하면서 1,000건마다 QRY-08 batch → QRY-09(DONE). 형식 오류 줄에서 예외 → 전체 ROLLBACK → `recordImportFailure`(`REQUIRES_NEW`)가 FAILED만 기록. 같은 파일 동시 업로드는 부분 UNIQUE 인덱스에서 대기 → 23505 "이미 가져온 파일" 또는 55P03 "가져오는 중". 연결이 끊기면 커밋 전이라 PostgreSQL이 자동 ROLLBACK.
- **문서 수정**(`WikiService.updatePage`): QRY-15 `UPDATE … WHERE page_id=? AND version=?` 가 0행이면 `VersionConflictException` → 화면에 최신 내용과 내가 쓴 내용을 나란히(409).
- **권한**: 앱의 if문이 아니라 QRY-14/QRY-17 SQL 안에서(방 멤버 JOIN + 공개 범위 + 친구 EXISTS). 볼 수 없는 문서는 404로 존재 자체를 숨김.
- **통계·검색**: `REPEATABLE READ, readOnly` → QRY-23과 QRY-24, QRY-33(건수)과 QRY-22(한 쪽)가 같은 스냅샷. 기능별 BEGIN/COMMIT 위치·격리 수준 표는 [설계 문서 7장](docs/TalkWiki_design.md#7-주요-기능의-실제-sql과-트랜잭션-경계-e20).
- **재시도**: 교착(40P01)·직렬화 실패(40001)는 `TxRetry`가 트랜잭션 전체를 100/200/400ms 간격으로 최대 3번 다시 실행. 쓰기 순서를 고정해 교착 자체를 예방하고, TEST-11에서 반대 순서 잠금 → 한쪽만 40P01, 같은 순서 → 교착 없음을 확인.
- 모든 SQL은 파라미터 바인딩(PreparedStatement). 검색어의 `\ % _`는 이스케이프.

</details>
