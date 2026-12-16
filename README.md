# TalkWiki

단톡방마다 생기는 작은 위키. 카카오톡 "대화 내보내기" txt를 가져와 메시지를 PostgreSQL에 저장하고, 그 메시지를 근거로 방 멤버가 위키 문서를 만들고 함께 고친다. 문서마다 **나만 / 친구 / 방 전체** 공개 범위가 있고, 동시 수정은 버전 번호 기반 낙관적 잠금으로 막는다.

데이터베이스체제(경민기 교수님) 1인 텀프로젝트 · 신승연

- **실행 중인 주소(실습 서버): http://203.252.136.17:60418** — 테스트 계정 `seungyeon` / `password1`
- 시연 대본: [`docs/demo-script.md`](docs/demo-script.md) · 테스트 결과: [`tests/results/`](tests/results/)

- Java 21 · Spring Boot 3.5 · Spring JDBC(`JdbcTemplate`/`NamedParameterJdbcTemplate`, 모든 SQL 직접 작성, JPA 없음) · Thymeleaf · BCrypt(spring-security-crypto)
- PostgreSQL 16 (확장 `pg_trgm`, seed에서만 `pgcrypto`)

## 실행 (재현 절차, TEST-10)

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
| `DB_URL` | `jdbc:postgresql://localhost:5432/talkwiki` | 실습 서버: `jdbc:postgresql://127.0.0.1:15433/<서버 아이디>` |
| `DB_USER` / `DB_PASSWORD` | OS 사용자 / 없음 | |
| `PORT` | `8080` | 실습 서버는 60000~60999 중 하나 |
| `IMPORT_BATCH_DELAY_MS` | `0` | 시연용. 가져오기 1,000건마다 쉬는 시간(ms). 중단·동시 업로드 시연 때 `300` |

## 실습 서버 배포 (203.252.136.17)

서버에는 Java가 없어서 홈 폴더에 JRE 21을 풀어 쓰고, jar를 `nohup`으로 띄운다. DB 비밀번호는 코드·깃에 넣지 않고 서버의 `~/talkwiki/server.env`(권한 600)에만 둔다.

```bash
./gradlew bootJar -x test
scp -P 22222 build/libs/talkwiki-0.1.0.jar db/schema.sql db/seed.sql shinisme@203.252.136.17:talkwiki/
ssh -p 22222 shinisme@203.252.136.17
  # 최초 1회: JRE 21
  curl -sL -o jre.tgz "https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jre/hotspot/normal/eclipse"
  mkdir -p ~/jre21 && tar xzf jre.tgz -C ~/jre21 --strip-components=1
  # ~/talkwiki/server.env (커밋 금지)
  #   DB_URL=jdbc:postgresql://203.252.136.17:15433/shinisme
  #   DB_USER=shinisme
  #   DB_PASSWORD=...
  #   PORT=60418                  (60000~60999 중 빈 번호)
  #   IMPORT_BATCH_DELAY_MS=300   (시연용 느린 가져오기)
  bash ~/talkwiki/reset.sh        # schema.sql → seed.sql
  bash ~/talkwiki/run.sh          # nohup java -jar … (재시작도 같은 명령, 중지는 run.sh stop)
```

- 서버 안에서 DB는 공지의 `127.0.0.1:15433`이 열려 있지 않아서, 같은 DB를 `203.252.136.17:15433`으로 접속한다.
- 서버 대상 테스트: `BASE=http://203.252.136.17:60418 DB="host=203.252.136.17 port=15433 user=shinisme dbname=shinisme" DBNAME=shinisme PGPASSWORD=… bash tests/e2e.sh`

## 시연 장면 (자세한 대본·확인 SQL: `docs/demo-script.md`)

| 장면 | 보여 주는 것 | DB 근거 |
|---|---|---|
| 1. 정상 | 카톡 txt 가져오기 → 기간·키워드 검색 → 근거 메시지로 문서 작성 → 다른 멤버 화면에 보임, 비멤버는 403/404 | import_job DONE 개수 = 들어간 행 수, 권한은 SQL(QRY-14/17) |
| 2. 동시 수정 충돌 | 민지·도윤이 같은 문서 v2를 동시에 수정 → 민지 v3 성공, 도윤은 충돌 화면(내 글 보존) → 합쳐서 v4 | `UPDATE … WHERE version=?` 0행 = 충돌, 이력 중복 없음 |
| 3. 잘못된 입력 | 1503번째 줄 깨진 파일, 같은 파일 재업로드, 없는 초대 코드, SQL 인젝션 로그인, 중복 아이디 | 전체 ROLLBACK + FAILED만 REQUIRES_NEW 기록, CHECK·UNIQUE·FK |
| 4. 중단 롤백 | 5만 줄 가져오기 도중 `pg_terminate_backend` → 메시지 0건 저장, 다시 올리면 정상 | 커밋 전 연결 끊김 → 자동 ROLLBACK, RUNNING 작업 안 남음 |

## 테스트 (spec.xlsx Test 시트)

```bash
python3 tests/make_samples.py     # 가짜 카톡 파일 3개 생성 (이미 들어 있음)
bash tests/reset_db.sh
bash tests/e2e.sh                 # 앱 실행 중. SC-01~04, TEST-01·02·04·05·07·08·09·10 (41개 확인)
IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun   # 앱을 느린 가져오기 모드로 다시 실행한 뒤
bash tests/concurrency.sh         # TEST-01(psql 두 세션), TEST-04(동시 업로드), TEST-03(연결 끊기) (11개 확인)
# 결과: tests/results/test-run-2026-12-13.txt(로컬), test-run-2026-12-16-server.txt(실습 서버) — 둘 다 e2e 41/41, 동시성 11/11
bash tests/bench_index.sh         # TEST-06 인덱스 전후 EXPLAIN ANALYZE 5회 평균 (DB는 바뀌지 않음)
EXTRA=200000 bash tests/bench_index.sh   # 가짜 20만 건을 더 넣은 상태로 비교(역시 롤백)
```

| 파일 | 용도 |
|---|---|
| `tests/KakaoTalk_정통24_1130.txt` | 1,250줄 정상 파일 (SC-01) |
| `tests/broken_1503.txt` | 1503번째 줄 시간이 `오후 25:61` (SC-03(a), TEST-02) |
| `tests/big_50000.txt` | 5만 줄 (SC-03(b), TEST-03) |

## 구조 — spec.xlsx ID와 코드 위치

| 기능 | 함수 (FUNC) | 질의 (QRY) | 소스 |
|---|---|---|---|
| FEAT-01 회원가입·로그인 | 01 signUp, 02 login | 01, 02 | `user/UserService`, `UserRepository` |
| FEAT-02 방 만들기·참여 | 03 createRoom, 04 joinByInviteCode | 03~06, 21 | `room/RoomService`, `RoomRepository` |
| FEAT-03 대화 가져오기 | 05 importChat, 06 recordImportFailure | 07~10, 21 | `imports/ImportService`, `ImportRepository`, `KakaoParser` |
| FEAT-04 문서 작성 | 07 createPage | 11~13, 21 | `wiki/WikiService`, `WikiRepository` |
| FEAT-05 수정·이력 | 08 updatePage, 09 listRevisions | 12, 14~16 | 〃 |
| FEAT-06 조회·공개 범위 | 10 getPage, 11 listVisiblePages, 12 changeVisibility | 14, 17, 18, 21 | 〃 |
| FEAT-07 친구 | 13 requestFriend, 14 acceptFriend | 19, 20 | `friend/FriendService` |
| FEAT-08 메시지 검색 | 15 searchMessages | 21, 22 | `search/SearchService` |
| FEAT-09 방 통계 | 16 roomStats | 21, 23, 24 | `stats/StatsService` |

SQL 위에는 모두 `/** QRY-xx … */` 주석이 있다. spec에 없는 질의는 `[추가 질의]`로 표시했다(내 방 목록, 친구 목록, 아이디로 사용자 찾기, 근거 메시지 표시, 최근 가져오기 기록, 방 이름) — v2 spec Query 시트에 QRY-25 ~ QRY-32로 추가함.

### 트랜잭션 처리 핵심

- **가져오기**(`ImportService.doImport`, `@Transactional`): `SET LOCAL lock_timeout='5s'` → QRY-21 → QRY-07(RUNNING) → 파싱하면서 1,000건마다 QRY-08 batch → QRY-09(DONE). 형식 오류 줄에서 예외 → 전체 ROLLBACK → `recordImportFailure`(`REQUIRES_NEW`)가 FAILED만 기록. 같은 파일 동시 업로드는 부분 UNIQUE 인덱스에서 대기 → 23505 "이미 가져온 파일" 또는 55P03 "가져오는 중". 연결이 끊기면 커밋 전이라 PostgreSQL이 자동 ROLLBACK.
- **문서 수정**(`WikiService.updatePage`): QRY-15 `UPDATE … WHERE page_id=? AND version=?` 가 0행이면 `VersionConflictException` → 화면에 최신 내용과 내가 쓴 내용을 나란히(409).
- **권한**: 앱의 if문이 아니라 QRY-14/QRY-17 SQL 안에서(방 멤버 JOIN + 공개 범위 + 친구 EXISTS). 볼 수 없는 문서는 404로 존재 자체를 숨김.
- **통계**: `REPEATABLE READ, readOnly` → QRY-23과 QRY-24가 같은 스냅샷.
- **재시도**: 교착(40P01)·직렬화 실패(40001)는 `TxRetry`가 트랜잭션 전체를 100/200/400ms 간격으로 최대 3번 다시 실행.
- 모든 SQL은 파라미터 바인딩(PreparedStatement). 검색어의 `\ % _`는 이스케이프.
