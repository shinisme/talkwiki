# TalkWiki 검증 보고서 (v3, 2026-12-17)

안내 자료 "검증 결과는 증거로 제출"의 네 시나리오(**정상 / 무결성 위반 / 동시성 / 성능**)를 한 파일로 모았다(F1~F4). 각 시나리오마다 **입력 → 기대 결과 → 실제 결과(앱 화면) → 실행 후 DB 상태(질의 결과)**를 남겼다(F5).

| 항목 | 내용 |
|---|---|
| 측정일 | 2026-12-17 (정렬·페이지네이션 배포 후 최종 재실행). 이전 결과 2026-12-13(로컬)·2026-12-16(서버)도 `tests/results/`에 보관 |
| 환경 | 실습 서버 203.252.136.17 — 앱 Spring Boot 3.5 jar(JRE 21.0.13), PostgreSQL **16.14**, HikariCP 최대 5개, 앱 → DB `127.0.0.1:5433`. 사양은 [4.1](#41-측정-환경과-데이터-규모-e17) |
| 데이터 | `db/seed.sql`: 사용자 5, 방 2, 메시지 22,000(방 1에 20,000), 문서 3 — 전부 직접 만든 가짜 데이터 |
| 결과 원본 | 스크립트 출력 [`tests/results/test-run-2026-12-17-server.txt`](../tests/results/test-run-2026-12-17-server.txt) · 화면+질의 증거 [`tests/results/evidence-2026-12-17-server.txt`](../tests/results/evidence-2026-12-17-server.txt) · 화면 [`docs/images/evidence/`](images/evidence/) |
| 재현 | `bash tests/reset_db.sh` → 앱 실행 → `bash tests/e2e.sh` / `IMPORT_BATCH_DELAY_MS=300`으로 재시작 후 `bash tests/concurrency.sh` / `bash tests/integrity.sh` / `bash tests/bench_index.sh` (`EXTRA=200000`) / `./gradlew test` / 증거 수집 `bash tests/evidence.sh` → 화면 `bash tests/render_evidence.sh` |

## 요약

| 시나리오 | 스크립트 | 결과 (실습 서버 12/17) | 이 문서 |
|---|---|---|---|
| F1 정상 (SC-01, TEST-09·10·12 포함) | `tests/e2e.sh` | **53 / 53 PASS** (결과 파일 [22~88행](../tests/results/test-run-2026-12-17-server.txt#L22-L88)) | [1장](#1-정상-시나리오-f1) |
| F2 무결성 위반·실패 (DB 제약 + 불변식) | `tests/integrity.sh` | **19 / 19 PASS** ([126~152행](../tests/results/test-run-2026-12-17-server.txt#L126-L152)) | [2장](#2-무결성-위반실패-f2) |
| F3 동시성·중단·교착 (TEST-01·03·04·11) | `tests/concurrency.sh` | **17 / 17 PASS** ([90~124행](../tests/results/test-run-2026-12-17-server.txt#L90-L124)) | [3장](#3-동시성-f3) |
| F3 교착 시 재시도 (앱 수준) | `./gradlew test` → `TxRetryTest` | **4 / 4 PASS** ([154~160행](../tests/results/test-run-2026-12-17-server.txt#L154-L160)) | [3장](#3-동시성-f3) |
| F4 성능: 인덱스 전후 실행 계획 (TEST-06) | `tests/bench_index.sh` | Seq Scan → Index Scan Backward, +20만 건에서 **8.6배**(서버) / **20.9배**(로컬) ([161~256행](../tests/results/test-run-2026-12-17-server.txt#L161-L256)) | [4장](#4-성능-인덱스-전후-실행-계획-f4) |
| F5 화면+질의 증거 | `tests/evidence.sh` | F1~F4 모두 기대와 일치 ([evidence 1~194행](../tests/results/evidence-2026-12-17-server.txt)) | 각 장의 화면·질의 블록 |

---

## 1. 정상 시나리오 (F1)

SC-01: 대화 가져오기 → 기간·키워드 검색 → 고른 메시지를 근거로 문서 작성. 증거 원본: [evidence 1~40행](../tests/results/evidence-2026-12-17-server.txt#L1-L40), 스크립트 판정: [결과 파일 27~34행](../tests/results/test-run-2026-12-17-server.txt#L27-L34).

| 단계 | 입력 | 기대 결과 | 실제 결과 (화면) | 실행 후 DB 상태 |
|---|---|---|---|---|
| 가져오기 | 승연이 방 1에 `tests/KakaoTalk_정통24_1130.txt`(1,250줄) 업로드 | 한 트랜잭션(QRY-07→08→09)으로 저장 | "메시지 1,213건을 가져왔습니다." | 방 1 메시지 20,000 → 21,213, `import_job` DONE, `imported_count` 1213 = 실제 행 1213 |
| 검색 | 11/20~11/30 + 키워드 "시험 범위" | 방 1 메시지만 최신순, 건수·쪽 표시 | 결과 목록 + 근거로 고를 체크박스 | 변화 없음(읽기 전용) |
| 문서 작성 | 제목 "기말 시험 범위", ROOM, 근거 메시지 2개 | 문서·이력 v1·근거 2행이 함께 생김 | "문서를 만들었습니다. (버전 1)" | `wiki_page` 3→4, `page_revision` 4→5, `page_source` 3→5 |

| 가져오기 | 검색 | 문서 작성 |
|---|---|---|
| ![가져오기 성공](images/evidence/f1_import.png) | ![검색 결과](images/evidence/f1_search.png) | ![문서 생성](images/evidence/f1_page.png) |

```text
[실행 전 DB]
 room1_messages | import_jobs | pages | revisions | sources
          20000 |           2 |     3 |         4 |       3
[실행 후 DB]
 room1_messages | import_jobs | pages | revisions | sources
          21213 |           3 |     4 |         5 |       5

SQL> SELECT job_id, file_name, status, total_lines, imported_count,
            (SELECT count(*) FROM chat_message m WHERE m.job_id = j.job_id) AS actual_rows
     FROM import_job j ORDER BY job_id DESC LIMIT 1
 job_id |         file_name         | status | total_lines | imported_count | actual_rows
      3 | KakaoTalk_정통24_1130.txt | DONE   |        1250 |           1213 |        1213

SQL> SELECT p.page_id, p.title, p.visibility, p.version, r.version AS rev, u.login_id AS author
     FROM wiki_page p JOIN page_revision r ON r.page_id = p.page_id JOIN users u ON u.user_id = p.author_id
     WHERE p.title = '기말 시험 범위'
 page_id |     title      | visibility | version | rev |  author
       4 | 기말 시험 범위 | ROOM       |       1 |   1 | seungyeon

SQL> SELECT s.message_id, m.sender_name, … FROM page_source s JOIN chat_message m USING (message_id) …
 message_id | sender_name |    sent     |          content
      23079 | 박하준      | 11-30 02:34 | 시험 범위 11주차까지래 (a)
      23176 | 신승연      | 11-30 23:35 | 시험 범위 12주차까지래 (a)
```

같은 e2e 실행에서 확인한 다른 정상 흐름: 방 통계의 보낸 사람별 합계 = 월별 합계(TEST-10, REPEATABLE READ, [85~87행](../tests/results/test-run-2026-12-17-server.txt#L85-L87)), 정렬·페이지 이동 12개 확인(TEST-12, [72~84행](../tests/results/test-run-2026-12-17-server.txt#L72-L84), 화면은 [4.6](#46-정렬페이지-이동-화면-test-12)).

## 2. 무결성 위반·실패 (F2)

### 2.1 앱에서 일으킨 위반과 롤백 (화면 + 질의)

증거 원본: [evidence 42~109행](../tests/results/evidence-2026-12-17-server.txt#L42-L109).

| # | 입력 | 위반 종류 | 기대 결과 | 실제 결과 (화면) | 실행 전 → 후 DB |
|---|---|---|---|---|---|
| a (TEST-02) | 1,503번째 줄 시간이 `오후 25:61`인 `broken_1503.txt` | 허용되지 않는 값 (파싱 오류, 도중 실패) | 가져오기 트랜잭션 전체 ROLLBACK(앞 1,502줄도 없음), 실패만 REQUIRES_NEW로 기록 | "1503번째 줄 시간 형식 오류: 오후 25:61. 아무 메시지도 저장하지 않았습니다." | 메시지 23,213 → **23,213**, `import_job` DONE 3 → DONE 3 + **FAILED 1**(error_message 기록) |
| b (TEST-07) | 이미 있는 아이디 `seungyeon`으로 가입 | 중복 키 `users_login_id_key` (23505) | 가입 거부 | "이미 쓰는 아이디입니다." | users 5 → **5** |
| c (TEST-08) | 서아가 방 1에 이미 쓰는 카톡 닉네임 '김민지'로 참여 | 중복 키 `room_member_room_id_kakao_name_key` (23505) | 참여 거부 | "이 방에서 이미 쓰는 카톡 닉네임입니다." | 방 1 멤버 4 → **4** |
| d (TEST-09) | 방 1 문서에 방 2 메시지를 근거로 연결 | 업무 규칙 BR-10 위반 (QRY-13 연결 행 수 ≠ 요청 수) | 문서 작성 트랜잭션 전체 ROLLBACK | 400 "근거 메시지 2개 중 1개가 이 방의 메시지가 아닙니다. 문서를 만들지 않았습니다." | pages/revisions/sources 4/5/5 → **4/5/5** |

| a 잘못된 줄 | b 중복 아이디 | c 중복 닉네임 | d 다른 방 메시지 |
|---|---|---|---|
| ![](images/evidence/f2_broken.png) | ![](images/evidence/f2_dup_signup.png) | ![](images/evidence/f2_dup_nick.png) | ![](images/evidence/f2_other_room.png) |

```text
[a 실행 전]  messages | status | count          [a 실행 후]  messages | status | count
                23213 | DONE   |     3                          23213 | DONE   |     3
                                                                23213 | FAILED |     1
SQL> SELECT job_id, file_name, status, imported_count, error_message FROM import_job WHERE status = 'FAILED' …
 job_id |    file_name    | status | imported_count |             error_message
      5 | broken_1503.txt | FAILED |                | 1503번째 줄 시간 형식 오류: 오후 25:61
```

실행 중 중단(TEST-03): 5만 줄 가져오기 도중 `pg_terminate_backend(pid)`로 연결을 끊으면, 커밋 전이므로 PostgreSQL이 전체를 롤백한다. 메시지 수 그대로, RUNNING 0건, 같은 파일 재업로드 시 49,060건 정상 저장([결과 파일 106~113행](../tests/results/test-run-2026-12-17-server.txt#L106-L113)).

### 2.2 DB 제약조건 직접 위반 (`tests/integrity.sh`)

각 문장을 `BEGIN … ROLLBACK` 안에서 실행해 PostgreSQL이 돌려준 SQLSTATE와 제약조건 이름을 확인했다 ([결과 파일 126~152행](../tests/results/test-run-2026-12-17-server.txt#L126-L152)).

| 분류 | 입력 | 기대 SQLSTATE | 실제 (제약조건 이름) |
|---|---|---|---|
| 중복 키 | `users.login_id = 'seungyeon'` 다시 추가 | 23505 | 23505 `users_login_id_key` |
| 중복 키 | 같은 방·같은 제목 문서 | 23505 | 23505 `wiki_page_room_id_title_key` |
| 중복 키 | 같은 문서의 같은 버전 이력 | 23505 | 23505 `page_revision_page_id_version_key` |
| 없는 FK | `page_source.message_id = 999999999` | 23503 | 23503 `page_source_message_id_fkey` |
| 없는 FK | `wiki_page.room_id = 999999` | 23503 | 23503 `wiki_page_room_id_fkey` |
| 없는 FK | 방 1 작업에 방 2 메시지 (복합 FK `(job_id, room_id)`) | 23503 | 23503 `chat_message_job_id_room_id_fkey` |
| 허용되지 않는 값 | `login_id = 'A B'` | 23514 | 23514 `users_login_id_check` |
| 허용되지 않는 값 | `visibility = 'PUBLIC'` | 23514 | 23514 `wiki_page_visibility_check` |
| 허용되지 않는 값 | `version = 0` | 23514 | 23514 `wiki_page_version_check` |
| 허용되지 않는 값 | 자기 자신과 친구 (`user_a_id = user_b_id`) | 23514 | 23514 `friendship_check` |
| 허용되지 않는 값 | `status = 'FAILED'`인데 `error_message` 없음 | 23514 | 23514 `import_job_check` |
| NULL | 문서 제목 NULL | 23502 | 23502 NOT NULL |
| 불변식 ×6 | 방장 없는 방 / 현재 버전 이력 없는 문서 / `version ≠ MAX(이력)` / 메시지 방 ≠ 작업 방 / 근거 메시지 다른 방 / DONE 건수 ≠ 실제 행 | 위반 0 | 6개 모두 0 |
| DB 상태 | users / wiki_page / page_source / friendship 행 수 | 변화 없음 | 5/3/3/3 → 5/3/3/3 |

앱은 이 SQLSTATE를 `common/SqlErrors.java`로 꺼내 사용자 메시지로 바꾼다(23505 → "이미 쓰는 아이디" 등).

## 3. 동시성 (F3)

### 3.1 같은 문서 동시 수정 (TEST-01, 화면 + 질의)

증거 원본: [evidence 111~145행](../tests/results/evidence-2026-12-17-server.txt#L111-L145).

| 입력 | 기대 결과 | 실제 결과 (화면) | 실행 후 DB 상태 |
|---|---|---|---|
| 민지·도윤이 '회비 안내'(page 1, **version 2**) 편집 화면을 같이 열고 민지 → 도윤 순서로 저장 | 민지만 성공(v3). 도윤은 `UPDATE … WHERE version = 2`가 0행 → ROLLBACK, 409 충돌 화면(쓴 글 보존). 성공 1건 | 민지 "저장했습니다. (버전 3)" / 도윤 **409** "민지님이 먼저 수정했습니다 (버전 3)…" | `wiki_page.version` 2 → **3**(한 번만), 이력 v3은 민지 1행뿐 |

| 민지 저장 성공 | 도윤 409 충돌 |
|---|---|
| ![](images/evidence/f3_minji_saved.png) | ![](images/evidence/f3_doyoon_conflict.png) |

```text
[실행 전] page_id | title     | version      [실행 후] page_id | title     | version
                1 | 회비 안내 |       2                      1 | 회비 안내 |       3
SQL> SELECT version, u.login_id AS editor, edit_summary FROM page_revision r JOIN users u … WHERE page_id = 1
 version |  editor   | edit_summary
       1 | seungyeon | 처음 작성
       2 | minji     | 금액 변경
       3 | minji     | 금액 변경        ← 성공 1건, 도윤의 v3은 없음
```

### 3.2 같은 파일 동시 업로드 (TEST-04, 화면 + 질의)

증거 원본: [evidence 146~172행](../tests/results/evidence-2026-12-17-server.txt#L146-L172).

| 입력 | 기대 결과 | 실제 결과 (화면) | 실행 후 DB 상태 |
|---|---|---|---|
| 승연·민지가 0.2초 차이로 같은 파일(1,250줄) 업로드 (가져오기는 1,000줄마다 0.3초 쉼) | 두 번째는 부분 UNIQUE 인덱스 `uq_import_job_room_file`에서 대기 → 첫 COMMIT 뒤 23505 → 안내. 성공 1건 | 승연 "메시지 1,213건을 가져왔습니다." / 민지 "이미 가져온 파일입니다 (12/17 17:17, 승연)." | DONE 작업 0 → **1**(seungyeon), 방 1 메시지 20,000 → 21,213 (**한 번만**) |

| 승연 (먼저) | 민지 (0.2초 뒤) |
|---|---|
| ![](images/evidence/f3_upload_a.png) | ![](images/evidence/f3_upload_b.png) |

```text
[실행 전] room1_messages | done_jobs     [실행 후] room1_messages | done_jobs
                   20000 |         0                      21213 |         1
SQL> SELECT j.job_id, j.status, j.imported_count, u.login_id AS uploader FROM import_job j JOIN users u …
 job_id | status | imported_count | uploader
      6 | DONE   |           1213 | seungyeon
```

### 3.3 DB 세션 수준 동시성·교착 (`tests/concurrency.sh`)

| 테스트 | 동시 요청 | 기대 결과 | 실제 결과 | 실행 후 DB 상태 |
|---|---|---|---|---|
| TEST-01 (psql 두 세션) | A·B가 같은 문서를 `version = 2` 조건으로 UPDATE, A는 2초 뒤 COMMIT | B는 A의 행 잠금을 기다린 뒤 WHERE를 다시 검사 → 0행 | B: `UPDATE 0`, 1.85초 대기 | `version` 2 → 3 한 번만 |
| TEST-04 앱 동시 업로드 | 승연·민지가 같은 파일 | 성공 1, 나머지 "이미 가져온 파일" | 그대로 | DONE 1건, 메시지 1,213건 한 번만 |
| TEST-04' 오래 걸리는 동시 업로드 | 5만 줄 파일을 승연이 가져오는 중 하준이 같은 파일 | `lock_timeout 5s` → 55P03 | 하준 5초 뒤 "다른 사람이 같은 파일을 가져오는 중입니다" | 큰 파일 DONE 1건 |
| TEST-11 교착 상태 | A: 문서 1 → 2, B: 문서 2 → 1 순서로 잠금 | `deadlock_timeout`(1초) 뒤 한쪽만 40P01로 롤백 | A `deadlock detected`, B COMMIT | 문서 1·2 version 각각 +1 |
| TEST-11' 잠금 순서 고정 | A·B 모두 문서 1 → 2 | 차례로 처리, 교착 없음 | 교착 0, 두 세션 모두 COMMIT | version 각각 +2 |
| TEST-11 앱 재시도 (JUnit) | `TxRetry.run()`에 40P01을 2번 던지는 트랜잭션 | 3번째에 성공 / 계속 실패하면 4번 시도 후 503 / 23505는 재시도 안 함 | 4 / 4 PASS | — |

**잠금·격리 수준·조건부 갱신·제약조건 조합**: 문서 수정은 편집 화면을 오래 열어 두므로 비관적 잠금(`SELECT … FOR UPDATE`) 대신 `version` 조건부 UPDATE(낙관적 잠금)를 쓴다. PostgreSQL READ COMMITTED에서는 먼저 잠근 트랜잭션이 끝나면 대기하던 UPDATE가 바뀐 행으로 WHERE를 다시 검사하므로 0행이 보장된다(TEST-01). 같은 파일 중복은 조건부 갱신이 아니라 **부분 UNIQUE 인덱스**가 막는다(먼저 INSERT한 행이 커밋될 때까지 두 번째 INSERT가 대기 → 23505). 통계와 검색 건수·목록은 같은 시점을 봐야 하므로 REPEATABLE READ 읽기 전용이다. 교착은 쓰기 순서를 `wiki_page → page_revision → page_source`, `import_job → chat_message`로 고정해 예방하고, 그래도 40P01·40001이 나면 `TxRetry`가 트랜잭션 전체를 다시 실행한다. 기능별 트랜잭션 경계는 [설계 문서 7장](TalkWiki_design.md#7-주요-기능의-실제-sql과-트랜잭션-경계-e20).

## 4. 성능: 인덱스 전후 실행 계획 (F4)

### 4.1 측정 환경과 데이터 규모 (E17)

| 구분 | 실습 서버 (주 측정) | 로컬 (비교) |
|---|---|---|
| 앱 호스트 | Ubuntu 24.04.5 LTS, kernel 6.8.0, AMD Ryzen Threadripper 3960X **48 코어**, RAM **251 GiB**, JRE 21.0.13 | Apple M5 10코어, RAM 24 GiB, macOS 26.7.1 |
| DB | **PostgreSQL 16.14** (x86_64 Alpine 컨테이너, 10.0.6.2:5432 ↔ 앱에서 127.0.0.1:5433), 여러 학생이 함께 사용 | **PostgreSQL 16.16** (Homebrew), 단독 사용 |
| DB 설정 | shared_buffers 128MB, work_mem 4MB, max_parallel_workers_per_gather 2, random_page_cost 4, effective_cache_size 4GB | 기본값 |
| 데이터 ① | 방 1 = 메시지 **20,000건** (전체 22,000건, 테이블 2,264 kB, `idx_chat_message_room_sent` 696 kB, trgm GIN 4,560 kB) | 같은 seed |
| 데이터 ② | ① + 측정용 가짜 메시지 **200,000건** (같은 트랜잭션 안에서 INSERT 후 ROLLBACK) → 22만 건 | 같음 |
| 핵심 이력 테이블 | `chat_message` 22,000행 (기준 1,000행 이상), `page_revision`·`import_job`은 시나리오 중 누적 | |

### 4.2 질의와 측정 방법

**질의 (QRY-22, 메시지 검색 최신순 1쪽)**: 방 1의 2026년 4월 메시지 중 "회비"가 들어간 것, 20건.

```sql
SELECT message_id, sent_at, sender_name, content
FROM chat_message
WHERE room_id = 1
  AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09'
  AND content ILIKE '%' || '회비' || '%'
ORDER BY sent_at DESC, message_id DESC
LIMIT 20 OFFSET 0;
```

**측정 방법** (`tests/bench_index.sh`): `BEGIN` → (인덱스 없음: `DROP INDEX idx_chat_message_room_sent, idx_chat_message_content_trgm`) → `ANALYZE` → `EXPLAIN (ANALYZE, BUFFERS)` 5회 → `ROLLBACK`. 20만 건 추가도 같은 트랜잭션 안이라 DB는 바뀌지 않는다. 같은 데이터·같은 조건에서 5회 평균과 실행 계획 노드를 비교한다.

### 4.3 결과

| 환경 · 데이터 | 인덱스 없음 | 인덱스 있음 | 차이 |
|---|---|---|---|
| 실습 서버, 2만 건 | Seq Scan **6.014 ms** | Incremental Sort + Index Scan Backward **2.010 ms** | 3.0배 |
| 실습 서버, +20만 건 | Parallel Seq Scan **18.983 ms** | Incremental Sort + Index Scan Backward **2.210 ms** | **8.6배** |
| 로컬, 2만 건 | Seq Scan 2.552 ms | Incremental Sort + Index Scan Backward 0.614 ms | 4.2배 |
| 로컬, +20만 건 | Parallel Seq Scan 12.685 ms | Incremental Sort + Index Scan Backward 0.607 ms | **20.9배** |

회차별 값: [결과 파일 161~188행](../tests/results/test-run-2026-12-17-server.txt#L161-L188)(서버), [230~256행](../tests/results/test-run-2026-12-17-server.txt#L230-L256)(로컬).

### 4.4 실행 계획 비교 (실습 서버, +20만 건, [결과 파일 190~229행](../tests/results/test-run-2026-12-17-server.txt#L190-L229))

```
-- 인덱스 없음
Limit (actual time=16.292..21.066 rows=20)
  Buffers: shared hit=6548 read=1793
  -> Gather Merge (Workers Launched: 2)
       -> Sort (Sort Key: sent_at DESC, message_id DESC; top-N heapsort)
            -> Parallel Seq Scan on chat_message (actual rows=15 loops=3)
                 Filter: (sent_at 범위) AND (content ~~* '%회비%') AND (room_id = 1)
                 Rows Removed by Filter: 73985          -- ×3 프로세스 = 약 22만 행을 읽고 버림
Execution Time: 21.102 ms

-- 인덱스 있음
Limit (actual time=2.123..2.125 rows=20)
  Buffers: shared hit=29
  -> Incremental Sort (Sort Key: sent_at DESC, message_id DESC; Presorted Key: sent_at)
       -> Index Scan Backward using idx_chat_message_room_sent on chat_message (actual rows=21)
            Index Cond: (room_id = 1) AND (sent_at >= '2026-04-01') AND (sent_at < '2026-05-01')
            Filter: (content ~~* '%회비%')
            Rows Removed by Filter: 1024              -- 4월 범위 끝에서부터 약 1,000행만 읽고 멈춤
Execution Time: 2.163 ms
```

### 4.5 분석

1. 인덱스가 없으면 테이블 전체(약 22만 행, 버퍼 8,341개)를 병렬로 읽은 뒤 조건에 맞는 행만 남기고, 정렬(top-N heapsort)까지 한다. 데이터가 늘면 시간이 그대로 늘어난다(2만 → 22만 건: 6.0 → 19.0 ms).
2. `(room_id, sent_at)` 복합 인덱스가 있으면 `room_id = 1`과 4월 범위를 **인덱스 조건**으로 바로 좁힌다. 인덱스가 `sent_at` 순서이므로 **역방향으로 읽으면 이미 최신순**이고, 같은 시각 안에서만 `message_id`로 다시 정렬하면 된다(Incremental Sort, Presorted Key: sent_at). 그래서 LIMIT 20을 채우면 바로 멈춘다. 읽은 버퍼가 8,341 → **29**로 줄었다.
3. 데이터가 10배 늘어도 인덱스 쪽 시간은 거의 같다(서버 2.01 → 2.21 ms, 로컬 0.61 → 0.61 ms). 비용이 "방·기간 범위 안에서 20건을 찾을 때까지 읽는 행 수"에만 비례하기 때문이다.
4. 정렬 보조키 `message_id`는 같은 시각 메시지의 순서를 고정한다. 이게 없으면 쪽을 넘길 때 같은 시각 메시지가 두 쪽에 겹치거나 빠질 수 있다(TEST-12 "1쪽과 2쪽 겹침 0").
5. 서버 절대 시간이 로컬보다 긴 것은 여러 학생이 함께 쓰는 컨테이너 DB이고 shared_buffers가 128MB이기 때문이다(인덱스 없음 계획에서 `read=1793` = 디스크에서 읽은 블록). 실행 계획 노드와 개선 방향은 두 환경에서 같다.
6. 키워드 조건(`ILIKE '%회비%'`)은 B-tree로 찾을 수 없어 Filter로 남는다. 기간 없이 키워드만 검색하는 경우를 위해 `pg_trgm` GIN 인덱스(`idx_chat_message_content_trgm`)를 함께 둔다.
7. OFFSET 방식은 뒤쪽 쪽일수록 앞의 행을 건너뛰며 읽는다. 한 방·한 기간 결과가 수천 건(예: 4월 2,273건 = 114쪽) 규모라 OFFSET으로 충분하다고 판단했고, 더 커지면 `(sent_at, message_id) < (마지막 값)` 키셋 방식으로 바꿀 수 있다.

### 4.6 정렬·페이지 이동 화면 (TEST-12)

증거 원본: [evidence 174~194행](../tests/results/evidence-2026-12-17-server.txt#L174-L194). 방 1의 4월 메시지 전체(2,273건)를 **보낸 사람순 2쪽**으로 연 화면과, 같은 조건의 SQL `ORDER BY sender_name ASC, sent_at DESC, message_id DESC LIMIT 20 OFFSET 20`의 결과가 같은 순서인지 비교했다.

| 입력 | 기대 결과 | 실제 결과 (화면) | 질의 결과 |
|---|---|---|---|
| `/rooms/1/messages?from=2026-04-01&to=2026-04-30&sort=SENDER&page=2` | 2,273건, 114쪽, 2쪽 = OFFSET 20 | "결과 2,273건 중 21–40 · 보낸 사람순 · 2 / 114쪽", 첫 5개 4491 4486 4481 4476 4471 | `count` 2273, `ceil(/20)` 114, OFFSET 20 첫 5개 4491 4486 4481 4476 4471 (같음) |

![정렬·페이지 이동](images/evidence/f4_paging.png)

## 5. 접근 제어 (TEST-05, [결과 파일 52~60, 69~71행](../tests/results/test-run-2026-12-17-server.txt#L52-L71))

| 입력 | 기대 결과 | 실제 결과 |
|---|---|---|
| 친구 공개(FRIENDS) 문서 2를 작성자 민지의 친구 승연이 열람 | 열림 | 200 |
| 같은 방이지만 친구 요청이 PENDING인 하준이 열람 | 존재 자체를 숨김 | 404, 목록에도 없음 |
| 방 멤버가 아닌 서아가 문서·방·통계에 접근 | 거부 | 문서 404, 방·통계 403 |
| 민지가 하준의 요청을 수락한 뒤 하준이 열람 | 열림 | 200 |
| 작성자가 아닌 하준이 공개 범위 변경 | 거부, 값 유지 | 403, FRIENDS 그대로 |

권한 검사는 앱의 if문이 아니라 QRY-14·QRY-17 SQL 안(방 멤버 JOIN + 공개 범위 + 친구 `EXISTS`)에서 한다. 비밀번호는 BCrypt 해시(`$2a$`)로만 저장하고, 모든 SQL은 PreparedStatement 파라미터 바인딩이다(정렬 옵션은 enum 허용 목록의 고정 문자열만 ORDER BY에 붙인다 — TEST-12 인젝션 시도 200·users 그대로).
