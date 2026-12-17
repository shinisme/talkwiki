# TalkWiki 최종 시연 대본

시연은 **실습 서버**에서 한다. 서버가 안 되면 노트북 로컬로 바꾼다(맨 아래 "플랜 B").

| 항목 | 값 |
|---|---|
| 앱 주소 | http://203.252.136.17:60418 |
| 계정 (모두 가짜) | `seungyeon`(승연) · `minji`(민지) · `doyoon`(도윤) · `hajun`(하준) · `seoa`(서아) / 비밀번호 `password1` |
| 서버 접속 | `ssh dbclass` (이 맥에는 키 등록됨) / 다른 PC: `ssh -p 22222 shinisme@203.252.136.17` |
| 서버 DB psql | `ssh dbclass` → `bash ~/talkwiki/psql.sh` |
| 가져오기 지연 | 서버는 `IMPORT_BATCH_DELAY_MS=300` (1,000줄마다 0.3초) → 5만 줄 파일이 약 15~20초 걸려서 중단 시연이 가능 |

## 시작 전 (5분 전)

1. `ssh dbclass 'bash ~/talkwiki/reset.sh'` → `users 5 / chat_message 22000 / wiki_page 3` 이 나오면 OK
2. 브라우저 창 2개를 나란히 띄운다: **왼쪽 = 일반 창(민지)**, **오른쪽 = 시크릿 창(도윤)**. 쿠키가 달라서 두 사람으로 따로 로그인된다.
3. 터미널 1개: `ssh dbclass` → `bash ~/talkwiki/psql.sh` 로 psql을 열어 둔다.
4. 업로드할 파일 위치: `~/Desktop/데베체/과제/talkwiki/tests/`
   - `KakaoTalk_정통24_1130.txt` (정상 1,250줄), `broken_1503.txt` (1503번째 줄 시간이 `오후 25:61`), `big_50000.txt` (5만 줄)

---

## 장면 1. 정상 흐름: 가져오기 → 검색 → 문서 만들기 (SC-01)

**말할 것:** "카톡 '대화 내보내기' 파일을 올리면 메시지가 DB에 들어가고, 그 메시지를 근거로 위키 문서를 만듭니다. 문서는 공개 범위와 버전이 있습니다."

1. 왼쪽 창에서 `seungyeon` 로그인 → **내 방** → `정통 24학번 동기방`
2. **대화 가져오기**에서 `KakaoTalk_정통24_1130.txt` 업로드 → "메시지 1,213건을 가져왔습니다." (빈 줄·시스템 메시지는 건너뜀)
3. 검색: 기간 `2026-11-20 ~ 2026-11-30`, 키워드 `시험 범위` → 결과에서 메시지 2개 체크 → **이 메시지로 문서 만들기**
4. 제목 `기말 시험 범위`, 공개 범위 **방 전체** → 저장 → "문서를 만들었습니다."
5. 오른쪽 창에서 `doyoon` 로그인 → 같은 방 문서 목록에 `기말 시험 범위`가 보인다.
6. (권한) `seoa`(방 멤버 아님)로 로그인해서 `/rooms/1` 주소를 직접 치면 **403**. 친구 공개 문서 `/pages/2`는 **404**(존재 자체를 숨김).

**psql 확인:**
```sql
-- 가져오기 작업과 실제 들어간 행 수가 같은지
SELECT job_id, file_name, status, imported_count FROM import_job ORDER BY job_id DESC LIMIT 3;
SELECT count(*) FROM chat_message WHERE job_id = (SELECT max(job_id) FROM import_job WHERE status='DONE');
-- 새 문서: 버전 1 이력 1행, 근거 메시지 2행
SELECT page_id, title, visibility, version FROM wiki_page ORDER BY page_id DESC LIMIT 1;
SELECT page_id, count(*) AS sources FROM page_source GROUP BY page_id ORDER BY page_id DESC LIMIT 1;
-- 권한은 앱 if문이 아니라 SQL 안에서 (QRY-17): 도윤이 볼 수 있는 문서
SELECT p.page_id, p.title, p.visibility
FROM wiki_page p JOIN room_member m ON m.room_id = p.room_id AND m.user_id = 3
WHERE p.visibility = 'ROOM' OR p.author_id = 3
   OR (p.visibility = 'FRIENDS' AND EXISTS (
        SELECT 1 FROM friendship f WHERE f.status='ACCEPTED'
          AND ((f.user_a_id, f.user_b_id) = (LEAST(3,p.author_id), GREATEST(3,p.author_id)))));
```

---

## 장면 2. 동시 수정 충돌 (SC-02, TEST-01) — "왜 DB를 써야 하나"에 대한 답

**말할 것:** "두 사람이 같은 문서를 동시에 고치면, 파일로 저장할 땐 나중에 저장한 사람이 앞사람 것을 덮어씁니다(갱신 손실). TalkWiki는 `UPDATE … WHERE version = ?` 로 한 사람만 성공시키고, 다른 사람에게는 충돌 화면을 보여 줍니다."

1. 왼쪽 `minji`, 오른쪽 `doyoon` 둘 다 `회비 안내` 문서 → **수정** 화면을 연다 (둘 다 버전 2를 보고 있음)
2. 민지: 내용을 `월 15,000원`으로 바꾸고 저장 → "저장했습니다. (버전 3)"
3. 도윤: 계좌를 바꾸고 저장 → **충돌 화면(409)** "민지님이 먼저 수정했습니다 (버전 3)". 최신 내용과 내가 쓴 내용이 나란히 보이고, 내 글은 사라지지 않음
4. 도윤: 두 내용을 합쳐 다시 저장 → "저장했습니다. (버전 4)"
5. **이력**에서 v1~v4가 모두 남아 있는 걸 보여 준다.

**psql 확인:**
```sql
SELECT page_id, version FROM wiki_page WHERE page_id = 1;                 -- 4
SELECT version, editor_id, edit_summary, created_at FROM page_revision
WHERE page_id = 1 ORDER BY version;                                     -- 1,2,3,4 각각 한 줄씩 (같은 버전 중복 없음)
```

**DB 수준으로 보여 주기 (psql 두 개):** 터미널을 하나 더 열어 `bash ~/talkwiki/psql.sh` (세션 B)
```sql
-- 세션 A
BEGIN;
UPDATE wiki_page SET version = version + 1 WHERE page_id = 1 AND version = 4;   -- UPDATE 1, 잠금 잡힘
-- 세션 B (A가 COMMIT할 때까지 멈춰서 기다림)
BEGIN;
UPDATE wiki_page SET version = version + 1 WHERE page_id = 1 AND version = 4;
-- 세션 A
COMMIT;
-- 세션 B: 이제 "UPDATE 0" → 앱은 이걸 충돌로 판단
ROLLBACK;
```
끝나면 `reset.sh`를 돌리거나 그냥 다음 장면으로 (버전만 5가 됨).

---

## 장면 3. 잘못된 입력 (TEST-02·07·08·09)

**말할 것:** "잘못된 값은 화면에서 한 번, DB 제약(CHECK·UNIQUE·FK)에서 한 번 더 막습니다. 그리고 1,502줄을 넣다가 1,503번째 줄에서 틀리면 앞의 1,502줄까지 전부 취소합니다."

1. **깨진 파일:** `hajun`으로 `정통 24학번 동기방` → `broken_1503.txt` 업로드 → "**1503번째 줄 시간 형식 오류: 오후 25:61**". 메시지는 한 건도 안 들어감
2. **같은 파일 다시:** 장면 1에서 올린 `KakaoTalk_정통24_1130.txt`를 다시 올림 → "이미 가져온 파일입니다 (날짜, 승연)."
3. **잘못된 참여:** 내 방 → 초대 코드 `XXXX0000` → "방을 찾을 수 없습니다" / 이미 쓰는 카톡 닉네임으로 참여 → "이미 쓰는 카톡 닉네임입니다"
4. **로그인 인젝션:** 로그아웃 → 아이디에 `' OR '1'='1` → "아이디 또는 비밀번호가 올바르지 않습니다" (Prepared Statement)
5. **가입 중복:** 아이디 `seungyeon`으로 가입 → "이미 쓰는 아이디입니다"

**psql 확인:**
```sql
-- 깨진 파일: FAILED 작업만 남고(실패 기록은 REQUIRES_NEW 별도 트랜잭션) 메시지는 0건
SELECT job_id, file_name, status, error_message FROM import_job ORDER BY job_id DESC LIMIT 2;
SELECT count(*) FROM chat_message WHERE job_id = (SELECT max(job_id) FROM import_job);   -- 0
-- DB 제약이 직접 막는 것 (앱을 거치지 않아도)
INSERT INTO users (login_id, password_hash, display_name) VALUES ('A B', 'x', '이상한아이디');  -- CHECK 위반
INSERT INTO page_source (page_id, message_id, added_by) VALUES (1, 999999999, 1);         -- FK 위반
-- 비밀번호는 BCrypt 해시만
SELECT login_id, left(password_hash, 7) FROM users;   -- $2a$10$...
```

---

## 장면 4. 가져오기 중단 → 전부 롤백 (SC-03(b), TEST-03)

**말할 것:** "5만 줄을 가져오는 도중에 연결이 끊기면, 커밋 전이라 PostgreSQL이 그 트랜잭션을 통째로 롤백합니다. 반만 들어간 데이터가 남지 않고, 같은 파일을 다시 올리면 처음부터 정상으로 들어갑니다."

1. psql에서 먼저 개수 확인: `SELECT count(*) FROM chat_message;`
2. `hajun`으로 `big_50000.txt` 업로드 (약 15~20초 걸림)
3. 업로드 중에 psql에서 가져오기 중인 연결을 찾아 끊는다:
   ```sql
   SELECT pid, state, left(query, 40) FROM pg_stat_activity
   WHERE datname = 'shinisme' AND pid <> pg_backend_pid() AND state <> 'idle';
   SELECT pg_terminate_backend(<위에서 나온 pid>);
   ```
4. 하준 화면: "가져오는 도중 DB 연결이 끊겨 작업을 취소했습니다. 커밋 전이라 아무 메시지도 저장되지 않았습니다. 같은 파일을 다시 올려 주세요."
5. psql: `SELECT count(*) FROM chat_message;` → 1번과 **같은 숫자**. `SELECT count(*) FROM import_job WHERE status='RUNNING';` → 0
6. 같은 파일을 다시 올리면 "메시지 49,060건을 가져왔습니다."

**다른 방법(앱을 죽이기):** 업로드 중에 `ssh dbclass 'bash ~/talkwiki/run.sh stop'` → 확인 후 `ssh dbclass 'bash ~/talkwiki/run.sh'` 로 다시 켠다. 이때도 행 수는 그대로다.

**같은 파일 동시 업로드(보너스, TEST-04):** 왼쪽 승연·오른쪽 민지가 `big_50000.txt`를 거의 동시에 올리면, 늦은 쪽은 5초 기다리다 "다른 사람이 같은 파일을 가져오는 중입니다"(lock_timeout 55P03), 먼저 끝난 뒤 올리면 "이미 가져온 파일입니다"(UNIQUE 23505).

---

## 망가졌을 때 되돌리기 (reset)

| 상황 | 할 일 |
|---|---|
| 데이터를 처음 상태로 | `ssh dbclass 'bash ~/talkwiki/reset.sh'` (앱은 켜 둔 채로 OK, 로그인만 다시) |
| 페이지가 안 열림 | `ssh dbclass 'tail -30 ~/talkwiki/app.log'` 확인 → `ssh dbclass 'bash ~/talkwiki/run.sh'` (재시작, 15초) |
| 포트 충돌(다른 학생이 60418을 씀) | `ssh dbclass` → `~/talkwiki/server.env`의 `PORT=` 를 60000~60999 중 빈 번호로 바꾸고 `bash ~/talkwiki/run.sh` |
| 서버 자체가 안 됨 | 아래 플랜 B |

## 플랜 B: 노트북 로컬

```bash
cd ~/Desktop/데베체/과제/talkwiki
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH="/opt/homebrew/opt/openjdk@21/bin:/opt/homebrew/opt/postgresql@16/bin:$PATH"
brew services start postgresql@16
bash tests/reset_db.sh                            # DB talkwiki 새로 만들기
IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun       # http://localhost:8080
psql -d talkwiki                                  # 위 장면의 SQL은 datname='talkwiki' 로 바꿔서
```

## 증거 (테스트 결과 파일)
- 로컬: `tests/results/test-run-2026-12-13.txt` — e2e 41/41, 동시성 11/11
- 실습 서버: `tests/results/test-run-2026-12-16-server.txt` — e2e 41/41, 동시성 11/11
- 실습 서버 최종(v3, 정렬·페이지 배포 후): `tests/results/test-run-2026-12-17-server.txt` — e2e 53/53(TEST-12 포함), 동시성 17/17(교착 TEST-11 포함), 무결성 19/19, 화면+질의 증거 `tests/results/evidence-2026-12-17-server.txt`
- 정상·실패·동시성·인덱스 분석을 모은 검증 보고서: `docs/verification-report.md`
