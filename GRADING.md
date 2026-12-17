# 채점 가이드 — TalkWiki

데이터베이스체제 텀프로젝트(1인 팀 TalkWiki) 평가 기준과 공지 요구사항이 저장소의 어느 파일·라인·테스트 결과에 있는지 정리한 표입니다. 링크는 모두 이 저장소 안의 파일입니다. 부족한 부분은 마지막 "알려진 한계"에 그대로 적었습니다.

- 라이브: http://203.252.136.17:60418 (테스트 계정 `seungyeon` / `password1`, 다른 계정 `minji` `doyoon` `hajun` `seoa`도 같은 비밀번호)
- 최종 테스트 결과(실습 서버 2026-12-17): [`tests/results/test-run-2026-12-17-server.txt`](tests/results/test-run-2026-12-17-server.txt) — e2e 41/41, 동시성 17/17, 무결성 13/13, JUnit 4/4
- 검증 보고서(정상·실패·동시성·인덱스): [`docs/verification-report.md`](docs/verification-report.md)
- 제출 문서: [`docs/TalkWiki_user-scenario.md`](docs/TalkWiki_user-scenario.md), [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf), [`docs/TalkWiki_spec.xlsx`](docs/TalkWiki_spec.xlsx)

## 1. 평가 기준별 근거 (총 100점)

| 기준 | 평가 내용 | 근거 (파일·라인) | 검증 결과 |
|---|---|---|---|
| **설계 25** | 요구사항과 ERD 일치 | spec.xlsx Requirement 13개 → Feature 9 → Function 16 → Query 32, Test 11 → REQ. Query 시트 "사용 테이블"이 ERD 9개 테이블 이름과 같음 | ID 연결 자동 검사: 끊긴 연결 없음 (REQ-13은 비기능 "재현성"이라 FEAT 없이 TEST-10에 연결, 비고에 명시) |
| | 관계·카디널리티 | [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) (PK·FK·UK·NN, 선 끝 1 / 0..1 / N), [README ERD(Mermaid)](README.md#-erd) | — |
| | 정규화 (3NF 근거, 반정규화 이유) | [user-scenario 4.2 (368~369행)](docs/TalkWiki_user-scenario.md#L368-L369): 본문은 `page_revision`에만, 친구 쌍 1행. `chat_message.room_id` 반정규화는 검색 인덱스용이며 복합 FK로 불일치를 막음 | 복합 FK 위반 23503 확인 (integrity.sh) |
| | 제약조건 | [`db/schema.sql`](db/schema.sql) — CHECK [14~17](db/schema.sql#L14-L17), [31~33](db/schema.sql#L31-L33), [75~76](db/schema.sql#L75-L76), 부분 UNIQUE [79~80](db/schema.sql#L79-L80), 복합 FK [94](db/schema.sql#L94), UNIQUE [55~56](db/schema.sql#L55-L56), [109](db/schema.sql#L109), [122](db/schema.sql#L122) | [integrity.sh 13/13](tests/results/test-run-2026-12-17-server.txt#L104-L123) |
| | 데이터 사전 | [user-scenario 4.2 테이블 구성](docs/TalkWiki_user-scenario.md#L354), ERD pdf(자료형·NN), `db/schema.sql`(기본값·주석) | — |
| **SQL·DB 활용 25** | 대표 SQL 8개 이상 (JOIN 3, 집계 2, 서브쿼리/CTE 1) | spec Query 시트 32개. JOIN 4개+EXISTS: QRY-14 [`WikiRepository.java:76`](src/main/java/com/talkwiki/wiki/WikiRepository.java#L76), CTE: QRY-17 [`:126`](src/main/java/com/talkwiki/wiki/WikiRepository.java#L126), 서브쿼리 INSERT…SELECT: QRY-13 [`:64`](src/main/java/com/talkwiki/wiki/WikiRepository.java#L64), 집계: QRY-23·24 [`StatsService.java:53-72`](src/main/java/com/talkwiki/stats/StatsService.java#L53-L72), 복합 조건 검색: QRY-22 [`SearchService.java:31`](src/main/java/com/talkwiki/search/SearchService.java#L31) | e2e SC-01, TEST-10 |
| | 통계 화면 (기간별·분류별) | 보낸 사람별·월별 메시지 수 화면 `/rooms/{id}/stats`, [`templates/stats.html`](src/main/resources/templates/stats.html) | TEST-10: 보낸 사람별 합계 = 월별 합계 |
| | 인덱스 설계 이유 | [user-scenario 4.4 (389~402행)](docs/TalkWiki_user-scenario.md#L389-L402), [`schema.sql:96-97`](db/schema.sql#L96-L97) | — |
| | 실행 계획(EXPLAIN) 비교 | [`tests/bench_index.sh`](tests/bench_index.sh), [검증 보고서 4장](docs/verification-report.md#4-성능-시나리오--인덱스-전후-실행-계획-test-06) | Seq Scan → Index Scan Backward, +20만 건 서버 4.5배 / 로컬 8.7배 ([결과 132~196행](tests/results/test-run-2026-12-17-server.txt#L132-L196)) |
| **무결성·트랜잭션 25** | 원자적 업무 트랜잭션 | 가져오기 [`ImportService.java:101-125`](src/main/java/com/talkwiki/imports/ImportService.java#L101-L125), 문서 작성 [`WikiService.java:30`](src/main/java/com/talkwiki/wiki/WikiService.java#L30), 방 만들기 `RoomService.createRoom` | TEST-02, TEST-09 |
| | 실패 시 롤백 | 실패 기록만 `REQUIRES_NEW` [`ImportService.java:129`](src/main/java/com/talkwiki/imports/ImportService.java#L129) | TEST-02(1,503번째 줄 오류 → 0건), TEST-03(연결 끊기 → 0건) [결과 29~33, 84~91행](tests/results/test-run-2026-12-17-server.txt#L84-L91) |
| | 갱신 손실 방지 | 낙관적 잠금 QRY-15 [`WikiRepository.java:101-110`](src/main/java/com/talkwiki/wiki/WikiRepository.java#L101-L110), 충돌 처리 [`WikiService.java:65-80`](src/main/java/com/talkwiki/wiki/WikiService.java#L65-L80) | TEST-01: psql B `UPDATE 0`, 앱 409, version 한 번만 증가 |
| | 동시 요청 (중복 신청) | 부분 UNIQUE + `lock_timeout 5s` [`ImportRepository.java:30`](src/main/java/com/talkwiki/imports/ImportRepository.java#L30) | TEST-04: 동시 업로드 중 1건만 DONE, 23505 / 55P03 |
| | 격리 수준 선택 | [user-scenario 4.3 (373~386행)](docs/TalkWiki_user-scenario.md#L373-L386), 통계 REPEATABLE READ [`StatsService.java:49`](src/main/java/com/talkwiki/stats/StatsService.java#L49) | TEST-10 |
| | 교착 상태 처리 | 잠금 순서 고정 + 40P01·40001 재시도 [`TxRetry.java`](src/main/java/com/talkwiki/common/TxRetry.java), 적용 위치 [`WikiController.java:67,116`](src/main/java/com/talkwiki/wiki/WikiController.java#L67), [`RoomController.java:115`](src/main/java/com/talkwiki/room/RoomController.java#L115) | TEST-11: 반대 순서 → 한쪽만 40P01, 같은 순서 → 교착 0 ([결과 92~100행](tests/results/test-run-2026-12-17-server.txt#L92-L100)), [`TxRetryTest`](src/test/java/com/talkwiki/common/TxRetryTest.java) 4/4 |
| **구현·재현성 15** | 핵심 기능 동작 | 라이브 서버, [README 주요 화면](README.md#-주요-화면), 시연 영상 [`docs/demo/TalkWiki_demo.mp4`](docs/demo/TalkWiki_demo.mp4) | e2e 41/41 |
| | 스키마·시드·실행 절차 | [`db/schema.sql`](db/schema.sql), [`db/seed.sql`](db/seed.sql), [`tests/reset_db.sh`](tests/reset_db.sh), [README 실행](README.md) | TEST-10: 빈 DB → users 5 / chat_message 22,000 / wiki_page 3 |
| | 비밀값 분리 | [`application.yml:5-10`](src/main/resources/application.yml#L5-L10) 환경변수, [`.gitignore`](.gitignore) (`.env`, `server.env`, `*.pid`) | git 이력 전체에 비밀번호 없음 (2026-12-17 확인) |
| | 접근 제어·해시·매개변수화 | 권한은 SQL 안(QRY-14/17), BCrypt [`UserService.java:15`](src/main/java/com/talkwiki/user/UserService.java#L15), LIKE 이스케이프 [`SearchService.java:60`](src/main/java/com/talkwiki/search/SearchService.java#L60), 모든 SQL `?`/`:name` 바인딩 | TEST-05(403/404), TEST-07(`' OR '1'='1` 실패, `$2a$` 해시) |
| **발표·기여 10** | 발표 자료·역할 | 시연 대본 [`docs/demo-script.md`](docs/demo-script.md), 역할 분담 [user-scenario 5장](docs/TalkWiki_user-scenario.md#L420) (1인 팀 전체 담당) | 시연 영상 111초 |

## 2. 공지 요구사항 대응표

| 출처 | 요구사항 | 대응 위치 | 상태 |
|---|---|---|---|
| 11/03 [3] | 파일명 `팀명_user-scenario.md`, `팀명_erd.pdf`, `팀명_spec.xlsx` (팀명 = TalkWiki) | `docs/TalkWiki_user-scenario.md`, `docs/TalkWiki_erd.pdf`, `docs/TalkWiki_spec.xlsx` | ✓ |
| 11/03 [3] | 시나리오 2개 이상, 1개는 예외 상황 | SC-01(정상), SC-02(동시 갱신), SC-03(잘못된 입력·중단), SC-04(권한) — [user-scenario 3장](docs/TalkWiki_user-scenario.md#L34) | ✓ 4개 |
| 11/03 [3] | 시스템 구조: 테이블 구성·트랜잭션 처리·인덱스·실행 환경 | [4.2](docs/TalkWiki_user-scenario.md#L354) · [4.3](docs/TalkWiki_user-scenario.md#L373) · [4.4](docs/TalkWiki_user-scenario.md#L389) · [4.5](docs/TalkWiki_user-scenario.md#L404) | ✓ |
| 11/03 [3] | 역할 분담 | [5장](docs/TalkWiki_user-scenario.md#L420) | ✓ |
| 11/03 [3] | UML 유스케이스 1개 + 시퀀스 1개 이상(트랜잭션 포함) | 유스케이스 [3.1](docs/TalkWiki_user-scenario.md#L226), 시퀀스 [3.2 낙관적 잠금](docs/TalkWiki_user-scenario.md#L269), [3.3 가져오기 롤백](docs/TalkWiki_user-scenario.md#L307) (Mermaid) | ✓ 유스케이스 1 + 시퀀스 2 |
| 11/03 [3] | ERD: 엔터티·속성·관계·PK·FK | [`docs/TalkWiki_erd.pdf`](docs/TalkWiki_erd.pdf) | ✓ |
| 11/03 [3] | spec: REQ 5개↑, 기능마다 FUNC 1개↑, TEST 3개↑ | REQ 13, FEAT 9(모두 FUNC 있음), FUNC 16, QRY 32, TEST 11 | ✓ |
| 11/03 [3] | ID 연결 REQ → FEAT → FUNC → QRY, TEST → REQ, FUNC "사용 질의 ID" | spec.xlsx 각 시트 | ✓ (자동 검사, 빈칸 없음) |
| 11/03 [3] | 문서의 테이블 이름 = ERD 테이블 이름 | Query 시트 "사용 테이블" 9종 모두 ERD에 있음 | ✓ |
| 11/03 [3] | Test 시트 "실제 결과, 통과 여부" | TEST-01~11 모두 채움 (실습 서버 12/17 기준, TEST-06은 로컬+서버) | ✓ |
| 11/03 [5] | 정규화(3NF), PK·FK·UNIQUE·CHECK, NULL 처리 | 위 "설계" 행, NULL 허용 컬럼은 ERD·schema에서 NN 없는 것(`kakao_name`, `accepted_at`, `error_message` 등)이며 CHECK로 상태와 묶음 | ✓ |
| 11/03 [5] | 트랜잭션 범위·갱신 손실·격리 수준·교착 상태 | [user-scenario 4.3](docs/TalkWiki_user-scenario.md#L373), TEST-01·04·11 | ✓ |
| 11/03 [5] | Prepared Statement, 인덱스+EXPLAIN, 실패 시 롤백·일관성 | TEST-07, TEST-06, TEST-02·03·09 | ✓ |
| 11/03 [6] | 시연: 정상, 동시 트랜잭션, 잘못된 입력, 실행 중 중단(롤백), 재현 절차 | [`docs/demo-script.md`](docs/demo-script.md) 4장면 + reset 절차, 시연 영상 | ✓ |
| 12/14 | 최종 제출 마감 12/19(토) 저녁 | README·user-scenario·spec 날짜 반영 | ✓ |
| 12/16 | 비밀번호를 코드·깃에 넣지 않기, `.env`는 `.gitignore` | [`.gitignore`](.gitignore), 서버 `server.env`(600)에만 | ✓ 이력 전체 검사 |
| 12/16 | 서버 안에서 DB는 `127.0.0.1:5433` | 서버 `DB_URL=jdbc:postgresql://127.0.0.1:5433/shinisme`, [README 배포](README.md) | ✓ |
| 공지 | 초기 DB 비밀번호 변경 | 변경함(값은 서버 `server.env`에만) | ✓ |
| 공지 | DB 연결 5개 이하 | [`application.yml:10`](src/main/resources/application.yml#L10) `maximum-pool-size: 5`, 서버 환경변수도 5 | ✓ |
| 공지 | 실제 개인정보 금지 | 시드·샘플 대화는 가짜 이름·더미 계좌(`3333-01-1234567`), 전화번호·이메일 없음 | ✓ (아래 한계 참고) |
| 안내 PPT | 제출물: 소스 저장소, DDL, 시드, 실행 안내, 주요 SQL 8개↑ | 이 저장소, `db/schema.sql`, `db/seed.sql`, README, spec Query 시트 | ✓ |
| 안내 PPT | 검증 보고서: 정상·실패·동시성·인덱스 전후 실행 계획 | [`docs/verification-report.md`](docs/verification-report.md) | ✓ |
| 안내 PPT | 핵심 이력 테이블 1,000행 이상 | `chat_message` 22,000행 (+측정용 20만 건, 롤백) | ✓ |

## 3. 직접 확인하는 방법

```bash
bash tests/reset_db.sh                  # 빈 DB → schema.sql → seed.sql
./gradlew bootRun                       # http://localhost:8080
bash tests/e2e.sh                       # 41개
bash tests/integrity.sh                 # 13개 (BEGIN … ROLLBACK, DB 변화 없음)
IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun   # 느린 가져오기로 재시작 후
bash tests/concurrency.sh               # 17개 (TEST-01·03·04·11)
bash tests/bench_index.sh; EXTRA=200000 bash tests/bench_index.sh
./gradlew test                          # TxRetryTest 4개
```

## 4. 알려진 한계

- **페이지네이션 없음**: 안내 PPT "검색과 목록"의 페이지네이션은 구현하지 않았다. 메시지 검색은 최신순 `LIMIT 50`, 가져오기 기록은 `LIMIT 10`이다.
- **사용자 역할**: 방장(OWNER)·방 멤버(MEMBER)·문서 작성자·비회원으로 나뉘지만, 방장 전용 기능은 초대 코드 공유 정도로 적다.
- **TEST-06 절대 시간**: 실습 서버는 여러 학생이 함께 쓰므로 로컬보다 느리다. 비교는 같은 환경 안의 전후 비율과 실행 계획으로 한다.
- **테스트 계정 이름**: 테스트 계정 `seungyeon`의 카톡 닉네임은 작성자 본인 이름이다. 나머지 이름은 모두 지어낸 것이다.
- 1인 팀이므로 "팀 기여"는 역할 분담 표의 전체 담당으로 대신한다.
