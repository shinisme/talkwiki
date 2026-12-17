# 채점 가이드 — TalkWiki

데이터베이스체제(INC4057 02분반) 1인 팀 TalkWiki. 공지·과제 안내·안내 PPT·강의 저장소 week16에서 뽑은 요구사항(A~G)마다 **근거 파일·라인 또는 테스트 결과**를 붙였습니다. 링크는 모두 이 저장소 안의 파일이고, 부족한 부분은 마지막 "알려진 한계"에 그대로 적었습니다.

| 바로 가기 | |
|---|---|
| 라이브 | http://203.252.136.17:60418 (테스트 계정 `seungyeon` / `password1`, `minji` `doyoon` `hajun` `seoa`도 같은 비밀번호, 모두 가짜) |
| **G1 기획·설계** | [`docs/TalkWiki_design.md`](docs/TalkWiki_design.md) (문제 정의·역할·업무 규칙·관계 스키마·FD/3NF·데이터 사전·SQL 분류·트랜잭션 경계) · [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) (ERD v3) · [`docs/TalkWiki_user-scenario.md`](docs/TalkWiki_user-scenario.md) · [`docs/TalkWiki_spec.xlsx`](docs/TalkWiki_spec.xlsx) |
| **G2 구현** | 소스 [`src/main/java/com/talkwiki/`](src/main/java/com/talkwiki/) · DDL [`db/schema.sql`](db/schema.sql) · 시드 [`db/seed.sql`](db/seed.sql) · 실행 안내 [README "실행"](README.md#L174-L199)·["실습 서버 접속"](README.md#L231-L260) · 주요 SQL 33개(spec Query 시트), 분류 [설계 6장](docs/TalkWiki_design.md#6-대표-sql-분류-join집계서브쿼리cte-e9) |
| **G3 검증 보고서** | [`docs/verification-report.md`](docs/verification-report.md) (정상·무결성 위반·동시성·인덱스 전후 실행 계획, 화면+질의 결과) |
| 최종 테스트 결과 | [`tests/results/test-run-2026-12-17-server.txt`](tests/results/test-run-2026-12-17-server.txt) — 실습 서버 2026-12-17: e2e **53/53**, 동시성 **17/17**, 무결성 **19/19**, JUnit **4/4**, 인덱스 +20만 건 **8.6배** · 화면+질의 증거 [`tests/results/evidence-2026-12-17-server.txt`](tests/results/evidence-2026-12-17-server.txt) |

## 1. 공지 요구사항 체크리스트 (A~G 전 항목)

표기: ✅ 충족(근거 있음) · ⏳ 저장소 밖 조치, 상대 응답 대기

### A. 일정·제출

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| A1 | 12/17(목) 18:50 발표, 발표자료 + 시연 동영상 (라이브 데모 없음) | ✅ | 시연 영상 [`docs/demo/TalkWiki_demo.mp4`](docs/demo/TalkWiki_demo.mp4) (123초), 장면 대본 [`docs/demo-script.md`](docs/demo-script.md) · [상세 발표 PPT](docs/TalkWiki_발표_상세본.pptx) · [상세 발표 대본](docs/TalkWiki_발표_상세대본.md) |
| A2 | 소스코드·문서 제출 12/19(토) 저녁, 레포·문서 날짜도 12/19 | ✅ | [README 1행](README.md#L1), [user-scenario 7행](docs/TalkWiki_user-scenario.md#L7), spec 안내 시트 "제출일 2026-12-19" |
| A3 | 문서 1차 과제란은 편집하면 늦은제출로 바뀜, 최종 제출은 별도 과제란 | ✅ | [제출안내 2~6행](제출안내.txt#L2-L6) |
| A4 | 수정본은 버전 올려 제출, 파일명 `TalkWiki_...` | ✅ | 세 문서 모두 **v3**: [user-scenario 8행](docs/TalkWiki_user-scenario.md#L8), ERD pdf 제목 "ERD (v3)", spec 안내 시트 "문서 버전 v3" + v3 변경 내역. 파일명 `TalkWiki_user-scenario.md` / `TalkWiki_erd.pdf` / `TalkWiki_spec.xlsx` |

### B. 실습 서버·DB

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| B1 | 본인 계정(shinisme)으로만 접속 | ✅ | 모든 접속·스크립트가 `shinisme` 계정·DB만 사용: [README 서버 배포](README.md#L201-L229), [결과 파일 1~6행](tests/results/test-run-2026-12-17-server.txt#L1-L6) |
| B2 | 서버 안 프로그램은 `127.0.0.1:5433` (외부 `203.252.136.17:15433`) | ✅ | 서버 `DB_URL=jdbc:postgresql://127.0.0.1:5433/shinisme` ([README 214행](README.md#L214), [224행](README.md#L224), [application.yml:5](src/main/resources/application.yml#L5)), 외부 테스트는 15433 ([결과 파일 3~4행](tests/results/test-run-2026-12-17-server.txt#L3-L4)) |
| B3 | 초기 DB 비밀번호 변경 | ✅ | 12/16 변경, 새 값은 서버 `server.env`(600)에만 — 깃·문서에 없음 ([README 216행](README.md#L216)) |
| B4 | 본인 DB 안에만 테이블 생성 | ✅ | 서버 `reset.sh`가 `shinisme` DB에 `schema.sql` → `seed.sql`만 실행, 새 DB 생성 없음 ([README 220행](README.md#L220)) |
| B5 | 앱 연결 풀 5개 이하, 안 쓰는 연결 닫기 | ✅ | [`application.yml:10`](src/main/resources/application.yml#L10) `maximum-pool-size: 5`, 서버 환경변수도 5 ([README 217행](README.md#L217), [225행](README.md#L225)) |
| B6 | 실제 개인정보 금지, 가상 데이터 | ✅ | 시드·샘플 대화·계정 모두 지어낸 데이터(더미 계좌 `3333-01-1234567`, 전화·이메일 없음). 예외는 "알려진 한계" |
| B7 | 비밀번호를 코드·GitHub에 넣지 않기, `.env`는 `.gitignore` | ✅ | [`application.yml:8`](src/main/resources/application.yml#L8) `${DB_PASSWORD:}`, [`.gitignore`](.gitignore) (`.env`, `server.env`, `*.pid`), 커밋 전 git 이력 전체·xlsx 내부 검사 0건 (2026-12-17) |
| B8 | 웹 포트 60000~60999 | ✅ | `PORT=60418` ([README 218행](README.md#L218)) — http://203.252.136.17:60418 |
| B9 | week16: `~/.ssh/config` Host tabularasa, VS Code Remote-SSH, 서버에 강의 저장소 clone, `psql -h 127.0.0.1 -p 5433`, `01_hello.sql`, (선택) .venv+psycopg, (선택) 터널 | ✅ | [README "실습 서버 접속 — week16 방식"](README.md#L231-L260): tabularasa 별칭 · 127.0.0.1:5433 · `ssh -N -L 15433:127.0.0.1:5433 tabularasa`. 2026-12-17 확인: 터널로 `chat_message` 22,000행 조회, 서버 `~/2026_DatabaseSystem/Codes/week16` 존재, `~/.pgpass` 권한 600 |
| B10 | 서버 연결을 미리 다 해 두기 (앱 상시 실행, 재시작 대비) | ✅ | `nohup` jar + crontab `*/5` 헬스체크·`@reboot` 재시작 ([README 226행](README.md#L226)), 라이브 주소 응답 |

### C. GitHub

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| C1 | 교수님 콜라보레이터 초대 (CurrensAdAstra = MinGi KYUNG) | ⏳ | write 권한 초대 보냄, 수락 대기. 강의 저장소 계정 HimmelsscheibeVonNebra는 조직이라 초대 대상 아님 |
| C2 | 레포만 보고 채점 가능: 요구사항 → 근거 파일·라인·테스트 결과 | ✅ | 이 문서, README 맨 위 링크, 소스의 `/** QRY-xx */`·`FUNC-xx` 주석 |
| C3 | 레포에 비밀값·실제 개인정보 없음 (git 이력 포함) | ⚠️ | 기존 공개 이력에 작성자 이름·학번이 포함됨 (최초 커밋 `5cda402`). DB 연결 비밀값은 환경변수로 관리. |

### D. 제출 문서

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| D1 | user-scenario: 시나리오 2개↑(1개 예외), 시스템 구조(테이블·트랜잭션·인덱스·실행 환경), 역할 분담 | ✅ | SC-01 정상 [42행](docs/TalkWiki_user-scenario.md#L42), SC-02 동시 갱신 [94행](docs/TalkWiki_user-scenario.md#L94), SC-03 잘못된 입력·중단 [142행](docs/TalkWiki_user-scenario.md#L142), SC-04 권한 [201행](docs/TalkWiki_user-scenario.md#L201) · 4.2 테이블 [359행](docs/TalkWiki_user-scenario.md#L359) · 4.3 트랜잭션 [378행](docs/TalkWiki_user-scenario.md#L378) · 4.4 인덱스 [394행](docs/TalkWiki_user-scenario.md#L394) · 4.5 실행 환경 [409행](docs/TalkWiki_user-scenario.md#L409) · 5 역할 분담 [425행](docs/TalkWiki_user-scenario.md#L425) |
| D2 | UML 유스케이스 1 + 시퀀스 1↑ (트랜잭션 포함) | ✅ | 유스케이스 [231행](docs/TalkWiki_user-scenario.md#L231), 시퀀스 낙관적 잠금 [274행](docs/TalkWiki_user-scenario.md#L274), 가져오기 롤백 [312행](docs/TalkWiki_user-scenario.md#L312) |
| D3 | erd.pdf: 엔터티·속성·관계·키(PK·FK) | ✅ | [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) 1쪽: 9개 엔터티 전 속성, PK/FK/UK/NN, 관계 R1~R16 |
| D4 | spec: 요구사항 5↑, 기능마다 함수 1↑, 테스트 3↑ | ✅ | REQ 13, FEAT 9(모두 FUNC 있음), FUNC 16, QRY 33, TEST 12 |
| D5 | Query 시트에 실제 SQL, Function 시트 "사용 질의 ID" | ✅ | QRY-01~33 SQL 원문, FUNC-01~16 사용 질의 ID 모두 채움 (FUNC-15 = QRY-21, 33, 22) |
| D6 | ID 연결 REQ → FEAT → FUNC → QRY, TEST → REQ | ✅ | 각 시트 "관련 ~ ID" 칸. 끊긴 연결 없음(REQ-13 재현성은 비기능이라 TEST-10에 연결) |
| D7 | 문서의 테이블 이름 = ERD 테이블 이름 | ✅ | Query 시트 "사용 테이블"·설계 문서·데이터 사전 모두 ERD의 9개 이름 |
| D8 | Test 시트 "실제 결과·통과 여부" | ✅ | TEST-01~12 모두 채움 (실습 서버 2026-12-17 기준) |
| D9 | AI 사용 가능, 내용은 본인이 설명 | ✅ | 설계 결정 이유를 문서에 직접 적음(설계 4장 비정규화, 검증 보고서 4.5 분석), 장면 대본 [`docs/demo-script.md`](docs/demo-script.md) |

### E. 공통 요구사항 (안내 PPT 3~6장)

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| E1 | 문제 정의: 누가·어떤 불편·무엇을 해결 | ✅ | [설계 1장](docs/TalkWiki_design.md#1-문제-정의-e1), [user-scenario 1장](docs/TalkWiki_user-scenario.md#L17) |
| E2 | 핵심 업무 흐름 3개↑ + 웹 화면 | ✅ | 가져오기·검색·문서 작성/수정·친구·통계 — [README 주요 화면](README.md#L32-L40) 10개 화면 |
| E3 | 역할 2종↑, 핵심 시나리오 3개↑, 업무 규칙 5개↑ | ✅ | 역할 5종 [설계 2.1](docs/TalkWiki_design.md#L29-L37), 시나리오 5개 [2.2](docs/TalkWiki_design.md#L39-L47), 업무 규칙 12개 BR-01~12 [2.3](docs/TalkWiki_design.md#L49-L64) (각각 강제하는 제약·코드 위치) |
| E4 | ERD + 관계 스키마, 테이블 6↑, 카디널리티·선택성 | ✅ | 테이블 9개. 관계 스키마 [설계 3.1](docs/TalkWiki_design.md#L70-L96), 관계 16개의 카디널리티·선택성·ON DELETE [3.2](docs/TalkWiki_design.md#L98-L122), ERD v3 pdf(crow's foot `\|\|` `o{` `\|{` + 관계표 + 관계 스키마, 3쪽) |
| E5 | 정규화: 함수 종속과 3NF 근거, 비정규화 이유·위험 | ✅ | 테이블별 FD·후보키·판정 [설계 4장](docs/TalkWiki_design.md#L124-L140), 비정규화 ① `chat_message.room_id` [4.1](docs/TalkWiki_design.md#L142-L148), ② `wiki_page.version` [4.2](docs/TalkWiki_design.md#L150-L156) — 위험은 불변식 검사로 확인([결과 142~148행](tests/results/test-run-2026-12-17-server.txt#L142-L148)) |
| E6 | 데이터 사전: 컬럼 의미·자료형·PK/FK·NULL·기본값 | ✅ | [설계 5장](docs/TalkWiki_design.md#L163-L282) 9개 테이블 58개 컬럼 — DB 카탈로그에서 뽑아 `schema.sql`과 일치, CHECK 20개 개수 대조 |
| E7 | 등록·조회·수정·삭제 또는 상태 변경 | ✅ | 등록(가입·방·문서·가져오기), 조회(목록·검색·이력·통계), 수정(문서 버전, 공개 범위 QRY-18), 상태 변경(친구 PENDING→ACCEPTED QRY-20, 작업 RUNNING→DONE/FAILED QRY-09) |
| E8 | 복합 조건 검색 1↑, **정렬과 페이지네이션** | ✅ | 방+기간+키워드 검색, 정렬 3종(최신순/오래된순/보낸 사람순) + `LIMIT 20 OFFSET` — [`SearchService.java:34-59`](src/main/java/com/talkwiki/search/SearchService.java#L34-L59) (정렬 허용 목록), [`:83-133`](src/main/java/com/talkwiki/search/SearchService.java#L83-L133) (QRY-33 건수 + QRY-22 한 쪽), 화면 [`room.html:53`](src/main/resources/templates/room.html#L53) 정렬, [`:71-81`](src/main/resources/templates/room.html#L71-L81) 페이지 이동. 실습 서버 재확인에서 정렬 3종·페이지 4개 각각 20건이 직접 SQL과 일치. TEST-12 12/12 ([결과 72~84행](tests/results/test-run-2026-12-17-server.txt#L72-L84)), 화면 [검증 4.6](docs/verification-report.md#46-정렬페이지-이동-화면-test-12) |
| E9 | 대표 SQL 8↑: JOIN 3, 집계 2, 서브쿼리/CTE 1 | ✅ | 33개 중 JOIN 9 / 집계 4 / 서브쿼리·CTE 4 — QRY ID별 표 [설계 6장](docs/TalkWiki_design.md#L284-L304) |
| E10 | 통계 화면: 기간별·분류별 집계 | ✅ | 월별(기간)·보낸 사람별(분류) [`StatsService.java:49-79`](src/main/java/com/talkwiki/stats/StatsService.java#L49-L79), [`stats.html`](src/main/resources/templates/stats.html). TEST-10 합계 일치 ([결과 85~87행](tests/results/test-run-2026-12-17-server.txt#L85-L87)) |
| E11 | 제약조건 PK/FK, UNIQUE, NOT NULL, CHECK | ✅ | [`schema.sql`](db/schema.sql) PK 9, FK 16, UNIQUE 8(+부분 UNIQUE 1), CHECK 20, NOT NULL. 위반 검증 [`integrity.sh`](tests/integrity.sh) 19/19 ([결과 126~152행](tests/results/test-run-2026-12-17-server.txt#L126-L152)) |
| E12 | 둘 이상의 변경을 묶는 업무 트랜잭션 | ✅ | 가져오기(import_job + chat_message ×n + import_job 갱신) [`ImportService.java:101-125`](src/main/java/com/talkwiki/imports/ImportService.java#L101-L125), 문서 작성 [`WikiService.java:30-60`](src/main/java/com/talkwiki/wiki/WikiService.java#L30-L60), 방 만들기 [`RoomService.java:31-51`](src/main/java/com/talkwiki/room/RoomService.java#L31-L51) |
| E13 | 중간 오류로 전체 롤백 검증 | ✅ | TEST-02 1,503번째 줄 오류 → 0건 + FAILED 기록, TEST-03 연결 끊기 → 0건, TEST-09 다른 방 메시지 → 문서 안 생김 ([검증 2.1](docs/verification-report.md#21-앱에서-일으킨-위반과-롤백-화면--질의)) |
| E14 | 동시 요청 경쟁 검증 + 잠금·격리·조건부 갱신·제약 조합 설명 | ✅ | TEST-01 낙관적 잠금, TEST-04 부분 UNIQUE + lock_timeout ([검증 3장](docs/verification-report.md#3-동시성-f3), 조합 설명은 3.3 끝), [user-scenario 4.3](docs/TalkWiki_user-scenario.md#L378) |
| E15 | 교착 상태 처리 | ✅ | 잠금 순서 고정 + [`TxRetry.java`](src/main/java/com/talkwiki/common/TxRetry.java), 적용 [`WikiController.java:67`](src/main/java/com/talkwiki/wiki/WikiController.java#L67)·[`:116`](src/main/java/com/talkwiki/wiki/WikiController.java#L116), [`RoomController.java:122`](src/main/java/com/talkwiki/room/RoomController.java#L122). TEST-11 ([결과 114~123행](tests/results/test-run-2026-12-17-server.txt#L114-L123)), JUnit 4/4 ([154~160행](tests/results/test-run-2026-12-17-server.txt#L154-L160)) |
| E16 | 인덱스 설계 이유 + EXPLAIN 전후 비교 | ✅ | 이유 [user-scenario 4.4](docs/TalkWiki_user-scenario.md#L394), [`schema.sql:96-97`](db/schema.sql#L96-L97). 전후 계획 [검증 4.4](docs/verification-report.md#L216-L238) — Parallel Seq Scan 18.98 ms → Index Scan Backward 2.21 ms |
| E17 | 핵심 이력 테이블 1,000행↑, 성능 비교에 규모·환경 | ✅ | `chat_message` 22,000행 (+측정용 20만 건). 서버 사양·PG 16.14·DB 설정·테이블 크기 [검증 4.1](docs/verification-report.md#41-측정-환경과-데이터-규모-e17), 원본 [결과 9~16행](tests/results/test-run-2026-12-17-server.txt#L9-L16) |
| E18 | 역할별 권한 검사, 비밀번호 해시, Prepared Statement | ✅ | 권한은 SQL 안(QRY-14/17 [`WikiRepository.java:76-152`](src/main/java/com/talkwiki/wiki/WikiRepository.java#L76-L152)), 멤버 확인 [`RoomService.java:76-80`](src/main/java/com/talkwiki/room/RoomService.java#L76-L80), BCrypt [`UserService.java:15`](src/main/java/com/talkwiki/user/UserService.java#L15), 모든 SQL `:name` 바인딩·정렬은 enum 허용 목록. TEST-05·07·12 |
| E19 | 재현 가능한 실행: 스키마·시드·절차, 비밀값은 환경변수 | ✅ | [`tests/reset_db.sh`](tests/reset_db.sh) → [README 실행](README.md#L174-L199), 비밀값 `${DB_PASSWORD}` [`application.yml:8`](src/main/resources/application.yml#L8). TEST-10 |
| E20 | ORM 없이 주요 기능의 실제 SQL과 트랜잭션 경계 | ✅ | 기능별 BEGIN/COMMIT 위치·격리 수준·재시도 표 + 실제 SQL [설계 7장](docs/TalkWiki_design.md#L306-L381) |

### F. 검증 증거

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| F1 | 정상: 입력·예상·실제·DB 변경 | ✅ | [검증 1장](docs/verification-report.md#1-정상-시나리오-f1) — 화면 3장 + 실행 전후 질의 |
| F2 | 무결성 위반: 중복 키·없는 FK·허용되지 않는 값 | ✅ | [검증 2장](docs/verification-report.md#2-무결성-위반실패-f2) — 앱 화면 4장 + 전후 질의, SQLSTATE 13개 + 불변식 6개 |
| F3 | 동시성: 동시 요청, 성공 건수, 최종 DB 상태 | ✅ | [검증 3장](docs/verification-report.md#3-동시성-f3) — 각 성공 1건, version 한 번만 증가, DONE 1건 |
| F4 | 성능: 같은 데이터·조건에서 실행 계획·측정 비교 | ✅ | [검증 4장](docs/verification-report.md#4-성능-인덱스-전후-실행-계획-f4) |
| F5 | 네 시나리오 모두 입력·기대·실제·실행 후 DB를 화면 + 질의 결과로 | ✅ | 화면 [`docs/images/evidence/`](docs/images/evidence/) 12장 + [`evidence-2026-12-17-server.txt`](tests/results/evidence-2026-12-17-server.txt) (수집 [`tests/evidence.sh`](tests/evidence.sh)) |
| F6 | 최종 시연: 정상·결과 검증 / 동시 트랜잭션·잘못된 입력·실행 중 중단 / 재현 절차 | ✅ | 시연 영상 123초, [`docs/demo-script.md`](docs/demo-script.md) 장면 1~4 + reset 절차 |

### G. 제출물·발표

| ID | 요구사항 | 상태 | 근거 |
|---|---|:-:|---|
| G1 | 기획·설계: 문제 정의, 요구사항, ERD, 관계 스키마, 정규화 근거, 데이터 사전 | ✅ | [`docs/TalkWiki_design.md`](docs/TalkWiki_design.md) 1·3·4·5장, 요구사항 [`docs/TalkWiki_spec.xlsx`](docs/TalkWiki_spec.xlsx) Requirement 시트, ERD [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) |
| G2 | 구현: 소스 저장소, DDL, 시드, 실행 안내, 주요 SQL 8↑ | ✅ | 이 저장소, [`db/schema.sql`](db/schema.sql), [`db/seed.sql`](db/seed.sql), [README 실행](README.md#L174-L199), SQL 33개(spec Query 시트, 분류 [설계 6장](docs/TalkWiki_design.md#6-대표-sql-분류-join집계서브쿼리cte-e9)) |
| G3 | 검증 보고서: 정상·실패·동시성·인덱스 전후 실행 계획과 분석 | ✅ | [`docs/verification-report.md`](docs/verification-report.md) 1~4장, 분석 [4.5](docs/verification-report.md#45-분석) |
| G4 | 발표: 핵심 업무·설계·검증 결과 중심 | ✅ | [상세 발표 PPT](docs/TalkWiki_발표_상세본.pptx) · [상세 발표 대본](docs/TalkWiki_발표_상세대본.md), 시연 영상·대본, 아래 2장의 평가 기준별 근거 |

## 2. 평가 기준별 근거 (설계 25 / SQL·DB 활용 25 / 무결성·트랜잭션 25 / 구현·재현성 15 / 발표·기여 10)

| 기준 | 보면 좋은 곳 |
|---|---|
| 설계 25 | [설계 문서](docs/TalkWiki_design.md) 2~5장 (역할·업무 규칙 → 관계 스키마·카디널리티 → FD/3NF·비정규화 → 데이터 사전), [ERD v3](docs/TalkWiki_erd.pdf) |
| SQL·DB 활용 25 | [설계 6장](docs/TalkWiki_design.md#6-대표-sql-분류-join집계서브쿼리cte-e9) SQL 분류, spec Query 시트 33개, 인덱스 전후 [검증 4장](docs/verification-report.md#4-성능-인덱스-전후-실행-계획-f4) |
| 무결성·트랜잭션 25 | [설계 7장](docs/TalkWiki_design.md#7-주요-기능의-실제-sql과-트랜잭션-경계-e20) 트랜잭션 경계, [검증 2·3장](docs/verification-report.md#2-무결성-위반실패-f2) 롤백·동시성·교착 |
| 구현·재현성 15 | 라이브 서버, [README](README.md) 실행·배포·week16 접속, `tests/*.sh` 전부 재실행 가능 |
| 발표·기여 10 | 시연 영상 123초 [`docs/demo/TalkWiki_demo.mp4`](docs/demo/TalkWiki_demo.mp4), 역할 분담 [user-scenario 5장](docs/TalkWiki_user-scenario.md#L425) (1인 팀 전체 담당) |

## 3. 직접 확인하는 방법

```bash
bash tests/reset_db.sh                  # 빈 DB → schema.sql → seed.sql
./gradlew bootRun                       # http://localhost:8080
bash tests/e2e.sh                       # 53개 (TEST-12 정렬·페이지 포함)
bash tests/integrity.sh                 # 19개 (BEGIN … ROLLBACK, DB 변화 없음)
IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun   # 느린 가져오기로 재시작 후
bash tests/concurrency.sh               # 17개 (TEST-01·03·04·11)
bash tests/bench_index.sh; EXTRA=200000 bash tests/bench_index.sh
./gradlew test                          # TxRetryTest 4개
bash tests/evidence.sh && bash tests/render_evidence.sh   # F1~F4 화면+질의 증거 다시 만들기
```

## 4. 알려진 한계

- **삭제 기능 없음**: 문서·방 삭제 화면은 없다. E7은 "상태 변경"(친구 수락, 가져오기 상태, 공개 범위, 문서 버전)으로 충족했고, DB에는 관계마다 ON DELETE CASCADE/NO ACTION을 정해 두었다(설계 3.2).
- **페이지네이션 방식**: OFFSET 방식이라 아주 뒤쪽 쪽은 앞 행을 건너뛰며 읽는다. 한 방·기간 결과가 수천 건 규모라 충분하다고 판단했고, 키셋 방식으로 바꾸는 방법은 검증 보고서 4.5-7에 적었다.
- **방장 전용 기능이 적음**: 방장(OWNER)과 멤버의 차이는 초대 코드 공유 정도다. 역할별 권한 검사의 핵심은 방 멤버/비멤버, 문서 작성자, 친구 여부다.
- **TEST-06 절대 시간**: 실습 서버는 여러 학생이 함께 쓰므로 로컬보다 느리다. 비교는 같은 환경 안의 전후 비율과 실행 계획으로 한다.
- **이름**: 테스트 계정 `seungyeon`의 카톡 닉네임과 문서 작성자 표기는 작성자 본인 이름이다. 나머지 사람 이름은 모두 지어낸 것이다.
- **C1 콜라보레이터**: 초대는 보냈고 수락은 교수님 쪽 조치라 저장소에서 확인할 수 없다.
- 1인 팀이므로 "팀 기여"는 역할 분담 표의 전체 담당으로 대신한다.
