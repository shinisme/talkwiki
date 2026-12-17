# TalkWiki 검증 보고서

안내 자료 "검증 결과는 증거로 제출"의 네 시나리오(정상, 무결성 위반·실패, 동시성, 성능)를 한 파일로 모았다. 각 항목마다 **입력 → 기대 결과 → 실제 결과 → 실행 후 DB 상태**를 적었고, 근거는 모두 저장소의 테스트 스크립트와 결과 파일이다.

| 항목 | 내용 |
|---|---|
| 측정일 | 2026-12-17 (최종), 이전 결과 2026-12-13(로컬)·2026-12-16(서버)도 보관 |
| 환경 | 실습 서버 203.252.136.17 — 앱 Spring Boot 3.5 jar(JRE 21), PostgreSQL 16.14, HikariCP 최대 5개, 앱 → DB `127.0.0.1:5433` |
| 데이터 | `db/seed.sql`: 사용자 5, 방 2, 메시지 22,000(방 1에 20,000), 문서 3 — 전부 직접 만든 가짜 데이터 |
| 결과 원본 | [`tests/results/test-run-2026-12-17-server.txt`](../tests/results/test-run-2026-12-17-server.txt) |
| 재현 | `bash tests/reset_db.sh` → 앱 실행 → `bash tests/e2e.sh` / `IMPORT_BATCH_DELAY_MS=300`으로 재시작 후 `bash tests/concurrency.sh` / `bash tests/integrity.sh` / `bash tests/bench_index.sh` / `./gradlew test` |

## 요약

| 묶음 | 스크립트 | 결과 (실습 서버 12/17) |
|---|---|---|
| 정상·입력 검증·권한 (SC-01~04, TEST-02·04·05·07·08·09·10) | `tests/e2e.sh` | **41 / 41 PASS** |
| 동시성·중단·교착 (TEST-01·03·04·11) | `tests/concurrency.sh` | **17 / 17 PASS** |
| 무결성 위반 (중복 키·없는 FK·허용되지 않는 값) | `tests/integrity.sh` | **13 / 13 PASS** |
| 교착 시 재시도 (앱 수준, DB 없이) | `./gradlew test` → `TxRetryTest` | **4 / 4 PASS** |
| 인덱스 전후 실행 계획 (TEST-06) | `tests/bench_index.sh` | Seq Scan → Index Scan, +20만 건에서 **4.5배**(서버) / **8.7배**(로컬) |

---

## 1. 정상 시나리오 (SC-01, 결과 파일 13~25행)

| 단계 | 입력 | 기대 결과 | 실제 결과 | 실행 후 DB 상태 |
|---|---|---|---|---|
| 가져오기 | 방 1에 `tests/KakaoTalk_정통24_1130.txt`(1,250줄) 업로드 | 한 트랜잭션으로 저장, 성공 메시지 | "메시지 1,213건을 가져왔습니다." | `import_job` DONE 1건, `imported_count` 1213 = `chat_message` 증가분 1213 |
| 검색 | 기간 11/20~11/30 + 키워드 "시험 범위" | 해당 방 메시지만 최신순 | 근거로 쓸 메시지 2개 선택 | 변화 없음(읽기) |
| 문서 작성 | 제목·내용·공개 범위 ROOM·근거 메시지 2개 | 문서·첫 이력·근거 연결이 함께 생김 | 문서 생성 성공 | `wiki_page` +1, `page_revision` v1 1행, `page_source` 2행 |
| 다른 멤버 열람 | 도윤 로그인 → 방 1 문서 목록 | 새 문서가 보임 | 보임 | — |
| 통계 | 방 1 통계 화면 | 보낸 사람별 합계 = 월별 합계 (REPEATABLE READ) | 일치 (TEST-10) | — |

## 2. 실패·무결성 위반

### 2.1 업무 실패와 롤백 (결과 파일 26~33, 84~91행)

| 테스트 | 입력 | 기대 결과 | 실제 결과 | 실행 후 DB 상태 |
|---|---|---|---|---|
| TEST-02 잘못된 줄 | 1,503번째 줄 시간이 `오후 25:61`인 파일 | 전체 ROLLBACK, 실패만 별도 기록 | "1503번째 줄 시간 형식 오류 … 아무 메시지도 저장하지 않았습니다." | `chat_message` 21,213 그대로(앞 1,502줄도 없음), `import_job` FAILED 1건(`REQUIRES_NEW`), RUNNING 0 |
| TEST-03 실행 중 중단 | 5만 줄 가져오는 중 3초 뒤 `pg_terminate_backend(pid)` | 커밋 전이므로 자동 ROLLBACK | "가져오는 도중 DB 연결이 끊겨 작업을 취소했습니다. 커밋 전이라 아무 메시지도 저장되지 않았습니다." | `chat_message` 23,213 그대로, RUNNING 0. 같은 파일 재업로드 → 49,060건 정상 |
| TEST-04 같은 파일 재업로드 | 이미 DONE인 파일을 다시 올림 | 부분 UNIQUE 위반(23505) → 안내 | "이미 가져온 파일입니다 (날짜, 올린 사람)" | DONE 1건 그대로 |
| TEST-09 다른 방 메시지 연결 | 방 1 문서에 방 2 메시지를 근거로 넣음 | `INSERT … SELECT` 행 수 불일치 → 전체 ROLLBACK | 400 "근거 메시지 2개 중 1개가 이 방의 메시지가 아닙니다" | `wiki_page`·`page_revision`·`page_source` 모두 그대로 |
| TEST-07 SQL 인젝션 | 아이디 `' OR '1'='1` | 바인딩되어 문자열로 비교 → 로그인 실패 | "아이디 또는 비밀번호가 올바르지 않습니다" | — |
| TEST-08 잘못된 참여 | 이미 쓰는 카톡 닉네임 / 없는 초대 코드 | UNIQUE(room_id, kakao_name) 위반 / 방 없음 | 각각 안내 메시지 | `room_member` 7행 그대로 |

### 2.2 DB 제약조건 위반 (`tests/integrity.sh`, 결과 파일 104~123행)

각 문장을 `BEGIN … ROLLBACK` 안에서 실행해 PostgreSQL이 돌려준 SQLSTATE를 확인했다.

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
| DB 상태 | users / wiki_page / page_source / friendship 행 수 | 변화 없음 | 5/3/3/3 → 5/3/3/3 |

앱은 이 SQLSTATE를 `common/SqlErrors.java`로 꺼내 사용자 메시지로 바꾼다(23505 → "이미 쓰는 아이디" 등).

## 3. 동시성 시나리오 (`tests/concurrency.sh`, 결과 파일 68~102행)

| 테스트 | 동시 요청 | 기대 결과 | 실제 결과 | 실행 후 DB 상태 |
|---|---|---|---|---|
| TEST-01 갱신 손실 방지 (psql 두 세션) | A·B가 같은 문서를 `version = 2` 조건으로 UPDATE, A는 2초 뒤 COMMIT | B는 A의 행 잠금을 기다린 뒤 WHERE를 다시 검사 → 0행 | B: `UPDATE 0`, 약 1.9초 대기 | `version` 2 → 3 한 번만 증가 |
| TEST-01 앱 화면 (e2e) | 민지·도윤이 v2 편집 화면을 열고 차례로 저장 | 민지 v3 성공, 도윤 409 충돌 화면(내 글 보존) | 그대로, 도윤이 합쳐서 다시 저장 → v4 | `page_revision` version 3은 1행뿐 |
| TEST-04 같은 파일 동시 업로드 | 승연·민지가 0.2초 차이로 같은 파일 업로드 | 두 번째는 부분 UNIQUE 인덱스에서 대기 → 첫 COMMIT 후 23505 | 승연 1,213건 / 민지 "이미 가져온 파일입니다 (12/17 17:01, 승연)" | DONE 1건, 메시지 1,213건 한 번만 |
| TEST-04' 오래 걸리는 동시 업로드 | 5만 줄 파일을 승연이 가져오는 중 하준이 같은 파일 | `lock_timeout 5s` → 55P03 | 하준 5초 뒤 "다른 사람이 같은 파일을 가져오는 중입니다" | 큰 파일 DONE 1건 |
| TEST-11 교착 상태 | A: 문서 1 → 2, B: 문서 2 → 1 순서로 잠금 | PostgreSQL이 `deadlock_timeout`(1초) 뒤 한쪽만 40P01로 롤백 | A `deadlock detected`, B COMMIT | 문서 1·2 version 각각 +1 (COMMIT한 쪽만) |
| TEST-11' 잠금 순서 고정 | A·B 모두 문서 1 → 2 순서 | 두 번째 세션은 기다렸다가 차례로 처리, 교착 없음 | 교착 0, 두 세션 모두 COMMIT | version 각각 +2 |
| TEST-11 앱 재시도 (JUnit) | `TxRetry.run()`에 40P01을 2번 던지는 트랜잭션 | 3번째 시도에서 성공 / 계속 실패하면 4번 시도 후 503 안내 / 23505는 재시도 안 함 | 4 / 4 PASS | — |

**잠금·격리 수준 선택 이유**: 문서 수정은 편집 화면을 오래 열어 두므로 비관적 잠금(`SELECT … FOR UPDATE`) 대신 `version` 조건부 UPDATE(낙관적 잠금)를 쓴다. PostgreSQL READ COMMITTED에서는 먼저 잠근 트랜잭션이 끝나면 대기하던 UPDATE가 바뀐 행으로 WHERE를 다시 검사하므로 0행이 보장된다(TEST-01). 통계는 두 집계가 같은 시점을 봐야 하므로 REPEATABLE READ 읽기 전용이다. 교착은 쓰기 순서를 `wiki_page → page_revision → page_source`, `import_job → chat_message`로 고정해 예방하고, 그래도 40P01·40001이 나면 `TxRetry`가 트랜잭션 전체를 다시 실행한다.

## 4. 성능 시나리오 — 인덱스 전후 실행 계획 (TEST-06, 결과 파일 132~196행)

**질의 (QRY-22, 메시지 검색)**: 방 1의 2026년 4월 메시지 중 "회비"가 들어간 것을 최신순 50건.

```sql
SELECT message_id, sent_at, sender_name, content
FROM chat_message
WHERE room_id = 1
  AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09'
  AND content ILIKE '%' || '회비' || '%'
ORDER BY sent_at DESC
LIMIT 50;
```

**측정 방법**: `BEGIN` → (인덱스 없음: `DROP INDEX idx_chat_message_room_sent, idx_chat_message_content_trgm`) → `ANALYZE` → `EXPLAIN (ANALYZE, BUFFERS)` 5회 → `ROLLBACK`. 20만 건 추가도 같은 트랜잭션 안이라 DB는 바뀌지 않는다. 한 번 잰 값이 아니라 5회 평균과 실행 계획 노드의 변화로 비교한다.

| 환경 · 데이터 | 인덱스 없음 | 인덱스 있음 | 차이 |
|---|---|---|---|
| 로컬, 방 1 = 2만 건 | Seq Scan 2.348 ms | Bitmap Index Scan 1.273 ms | 1.8배 |
| 로컬, +20만 건 | Seq Scan 10.816 ms | Index Scan Backward 1.249 ms | **8.7배** |
| 실습 서버, 2만 건 | Seq Scan 5.612 ms | Bitmap Index Scan 4.036 ms | 1.4배 |
| 실습 서버, +20만 건 | Parallel Seq Scan 19.088 ms | Index Scan Backward 4.225 ms | **4.5배** |

**실행 계획 비교 (실습 서버, +20만 건)**

```
-- 인덱스 없음
Limit (actual time=15.020..18.286 rows=45)
  -> Gather Merge (Workers Launched: 1)
       -> Sort (Sort Key: sent_at DESC)
            -> Parallel Seq Scan on chat_message (actual rows=22 loops=2)
                 Filter: (sent_at 범위) AND (content ~~* '%회비%') AND (room_id = 1)
                 Rows Removed by Filter: 110978          -- 행마다 ×2 워커 = 약 22만 행을 읽고 버림
                 Buffers: shared hit=2940
Execution Time: 18.323 ms

-- 인덱스 있음
Limit (actual time=0.165..4.817 rows=45)
  -> Index Scan Backward using idx_chat_message_room_sent on chat_message
       Index Cond: (room_id = 1) AND (sent_at >= '2026-04-01') AND (sent_at < '2026-05-01')
       Filter: (content ~~* '%회비%')
       Rows Removed by Filter: 2228                   -- 4월 범위 약 2,300행만 읽음
       Buffers: shared hit=56
Execution Time: 4.850 ms
```

**분석**

1. 인덱스가 없으면 테이블 전체(약 22만 행, 2,940 버퍼)를 읽은 뒤 조건에 맞는 45행만 남기고, `ORDER BY sent_at DESC`를 위해 정렬까지 한다. 데이터가 늘면 시간이 그대로 늘어난다(2만 → 22만 건: 5.6 → 19.1 ms).
2. `(room_id, sent_at)` 복합 인덱스가 있으면 `room_id = 1`과 4월 범위를 **인덱스 조건**으로 바로 좁힌다. 인덱스가 `sent_at` 순서로 정렬돼 있어 **역방향으로 읽기만 하면 최신순**이 되므로 Sort 노드가 사라지고, LIMIT 50에 도달하면 멈출 수 있다. 읽은 버퍼가 2,940 → 56으로 줄었다.
3. 데이터가 늘어도 인덱스 쪽 시간은 거의 같다(서버 4.0 → 4.2 ms, 로컬 1.27 → 1.25 ms). 차이는 "방·기간 범위 안 행 수"에만 비례하기 때문이다.
4. 2만 건에서는 차이가 작다(1.4~1.8배). 테이블이 작아 메모리에서 전체를 읽어도 빠르기 때문이고, 그래서 규모를 늘려 다시 비교했다.
5. 서버 절대 시간이 로컬보다 긴 것은 여러 학생이 같이 쓰는 DB 서버이기 때문이다. 실행 계획 노드와 감소 비율은 두 환경에서 같은 방향이다.
6. 키워드 조건(`ILIKE '%회비%'`)은 B-tree로 찾을 수 없어 Filter로 남는다. 기간 없이 키워드만 검색하는 경우를 위해 `pg_trgm` GIN 인덱스(`idx_chat_message_content_trgm`)를 함께 둔다.

## 5. 접근 제어 (TEST-05, 결과 파일 43~51, 60~62행)

| 입력 | 기대 결과 | 실제 결과 |
|---|---|---|
| 친구 공개(FRIENDS) 문서 2를 작성자 민지의 친구 승연이 열람 | 열림 | 200 |
| 같은 방이지만 친구 요청이 PENDING인 하준이 열람 | 존재 자체를 숨김 | 404, 목록에도 없음 |
| 방 멤버가 아닌 서아가 문서·방·통계에 접근 | 거부 | 문서 404, 방·통계 403 |
| 민지가 하준의 요청을 수락한 뒤 하준이 열람 | 열림 | 200 |
| 작성자가 아닌 하준이 공개 범위 변경 | 거부, 값 유지 | 403, FRIENDS 그대로 |

권한 검사는 앱의 if문이 아니라 QRY-14·QRY-17 SQL 안(방 멤버 JOIN + 공개 범위 + 친구 `EXISTS`)에서 한다. 비밀번호는 BCrypt 해시(`$2a$`)로만 저장하고, 모든 SQL은 PreparedStatement 파라미터 바인딩이다.
