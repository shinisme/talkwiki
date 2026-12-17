#!/bin/bash
# 무결성 위반 검증 (안내 PPT "무결성 위반: 중복 키, 존재하지 않는 FK, 허용되지 않는 값")
# 각 문장을 BEGIN … ROLLBACK 안에서 실행하고 SQLSTATE를 확인한다 → DB는 바뀌지 않는다.
#   bash tests/integrity.sh                     (로컬 talkwiki DB)
#   DB="host=… port=… user=… dbname=…" bash tests/integrity.sh   (PGPASSWORD는 환경변수로)
set -u
DB=${DB:-talkwiki}
PASS=0; FAIL=0
expect() {  # $1 설명, $2 기대 SQLSTATE, $3 SQL
  local out state
  out=$(psql -d "$DB" -X -q -At -v VERBOSITY=verbose 2>&1 <<SQL
BEGIN;
$3;
ROLLBACK;
SQL
)
  state=$(echo "$out" | grep -oE 'ERROR:  [0-9A-Z]{5}' | head -1 | awk '{print $2}')
  if [ "$state" = "$2" ]; then PASS=$((PASS+1)); echo "  PASS $1 → $state  ($(echo "$out" | grep -m1 'ERROR' | cut -c1-110))"
  else FAIL=$((FAIL+1)); echo "  FAIL $1 (기대 $2, 실제 ${state:-없음}) $out"; fi
}
before=$(psql -d "$DB" -Atc "SELECT (SELECT count(*) FROM users)||'/'||(SELECT count(*) FROM wiki_page)||'/'||(SELECT count(*) FROM page_source)||'/'||(SELECT count(*) FROM friendship)")

echo "== 중복 키 (UNIQUE / PK)"
expect "users.login_id 중복 가입" 23505 "INSERT INTO users (login_id, password_hash, display_name) VALUES ('seungyeon', 'x', '중복')"
expect "같은 방에 같은 제목 문서" 23505 "INSERT INTO wiki_page (room_id, title, author_id) SELECT room_id, title, author_id FROM wiki_page WHERE page_id = 1"
expect "같은 버전 이력 두 번 (page_id, version)" 23505 "INSERT INTO page_revision (page_id, version, content, editor_id) VALUES (1, 1, 'x', 1)"

echo "== 존재하지 않는 FK"
expect "없는 메시지를 근거로 연결" 23503 "INSERT INTO page_source (page_id, message_id, added_by) VALUES (1, 999999999, 1)"
expect "없는 방에 문서" 23503 "INSERT INTO wiki_page (room_id, title, author_id) VALUES (999999, '유령 방 문서', 1)"
expect "메시지의 방이 작업의 방과 다름 (복합 FK)" 23503 "INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content) SELECT 2, job_id, 999999, now(), 'x', 'x' FROM import_job WHERE room_id = 1 LIMIT 1"

echo "== 허용되지 않는 값 (CHECK / NOT NULL)"
expect "login_id에 공백·대문자 ('A B')" 23514 "INSERT INTO users (login_id, password_hash, display_name) VALUES ('A B', 'x', 'x')"
expect "공개 범위 'PUBLIC'" 23514 "UPDATE wiki_page SET visibility = 'PUBLIC' WHERE page_id = 1"
expect "version 0" 23514 "UPDATE wiki_page SET version = 0 WHERE page_id = 1"
expect "자기 자신과 친구 (user_a_id < user_b_id)" 23514 "INSERT INTO friendship (user_a_id, user_b_id, requested_by) VALUES (1, 1, 1)"
expect "FAILED인데 오류 메시지 없음" 23514 "INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash, status) VALUES (1, 1, 'x.txt', repeat('a', 64), 'FAILED')"
expect "제목 NULL" 23502 "INSERT INTO wiki_page (room_id, title, author_id) VALUES (1, NULL, 1)"

echo "== 불변식 (FK·CHECK만으로는 강제할 수 없는 규칙, 위반 행 0개여야 함 — docs/TalkWiki_design.md 3.2·4장)"
zero() {  # $1 설명, $2 위반 행을 세는 SQL
  local n; n=$(psql -d "$DB" -X -Atc "$2" 2>&1)
  if [ "$n" = "0" ]; then PASS=$((PASS+1)); echo "  PASS $1 → 위반 0"
  else FAIL=$((FAIL+1)); echo "  FAIL $1 → $n"; fi
}
zero "방장(OWNER) 없는 방 (R2 1..N, BR-03)" "SELECT count(*) FROM chat_room r WHERE NOT EXISTS (SELECT 1 FROM room_member m WHERE m.room_id = r.room_id AND m.role = 'OWNER')"
zero "현재 버전 이력이 없는 문서 (R12 1..N)" "SELECT count(*) FROM wiki_page p WHERE NOT EXISTS (SELECT 1 FROM page_revision r WHERE r.page_id = p.page_id AND r.version = p.version)"
zero "wiki_page.version ≠ MAX(page_revision.version) (비정규화 ②)" "SELECT count(*) FROM wiki_page p WHERE p.version <> (SELECT max(r.version) FROM page_revision r WHERE r.page_id = p.page_id)"
zero "메시지 방 ≠ 작업 방 (비정규화 ①)" "SELECT count(*) FROM chat_message m JOIN import_job j ON j.job_id = m.job_id WHERE m.room_id <> j.room_id"
zero "근거 메시지가 문서와 다른 방 (BR-10)" "SELECT count(*) FROM page_source s JOIN wiki_page p ON p.page_id = s.page_id JOIN chat_message m ON m.message_id = s.message_id WHERE m.room_id <> p.room_id"
zero "DONE 작업의 imported_count ≠ 실제 메시지 수 (BR-05)" "SELECT count(*) FROM import_job j WHERE j.status = 'DONE' AND j.imported_count <> (SELECT count(*) FROM chat_message m WHERE m.job_id = j.job_id)"

after=$(psql -d "$DB" -Atc "SELECT (SELECT count(*) FROM users)||'/'||(SELECT count(*) FROM wiki_page)||'/'||(SELECT count(*) FROM page_source)||'/'||(SELECT count(*) FROM friendship)")
echo "== 실행 후 DB 상태 (users/wiki_page/page_source/friendship): 전 $before → 후 $after"
if [ "$before" = "$after" ]; then PASS=$((PASS+1)); echo "  PASS 행 수 변화 없음"; else FAIL=$((FAIL+1)); echo "  FAIL 행 수가 바뀜"; fi
echo
echo "결과: PASS $PASS, FAIL $FAIL"
[ "$FAIL" -eq 0 ]
