#!/bin/bash
# 동시 트랜잭션·중단 시연 (TEST-01 psql 두 세션, TEST-04 동시 업로드, TEST-03 가져오기 중 연결 끊기,
#                          TEST-11 교착 상태 감지·잠금 순서 고정)
# 준비: bash tests/reset_db.sh 후, 가져오기를 일부러 느리게 해서 앱 실행
#   IMPORT_BATCH_DELAY_MS=300 ./gradlew bootRun
#   bash tests/concurrency.sh
set -u
BASE=${BASE:-http://localhost:8080}
DB=${DB:-talkwiki}
DBNAME=${DBNAME:-$DB}   # 원격 DB면 DB에 접속 문자열, DBNAME에 실제 DB 이름
HERE=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
PASS=0; FAIL=0
ok()   { PASS=$((PASS+1)); printf '  PASS %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf '  FAIL %s\n' "$1"; }
check(){ if [ "$2" = "$3" ]; then ok "$1 ($2)"; else bad "$1 (기대 $3, 실제 $2)"; fi; }
sql()  { psql -d "$DB" -Atc "$1"; }
login(){ curl -s -L -c "$TMP/$1" -b "$TMP/$1" -o /dev/null -d "loginId=$1&password=password1" "$BASE/login"; }
upload(){ curl -s -L -b "$TMP/$1" -c "$TMP/$1" -o "$TMP/$3" -w '%{http_code}' -F "file=@$2" "$BASE/rooms/1/imports"; }
msg()  { grep -o 'class="\(notice\|error\)">[^<]*' "$TMP/$1" | sed 's/.*">//' | tail -1; }
for u in seungyeon minji hajun; do login $u; done

echo "== TEST-01 (DB 수준) psql 세션 A·B가 같은 문서를 version 2로 동시에 UPDATE"
v=$(sql "SELECT version FROM wiki_page WHERE page_id=1")
# 세션 A: 잠금을 잡고 2초 동안 COMMIT하지 않음
psql -d "$DB" -Atq > "$TMP/a.out" 2>&1 <<SQL &
BEGIN;
UPDATE wiki_page SET version = version + 1 WHERE page_id = 1 AND version = $v;
INSERT INTO page_revision (page_id, version, content, editor_id, edit_summary)
VALUES (1, $v + 1, 'A가 쓴 내용', 2, 'psql 세션 A');
SELECT pg_sleep(2);
COMMIT;
SQL
sleep 0.5
start=$(date +%s.%N)
b=$(psql -d "$DB" -At 2>&1 <<SQL
BEGIN;
UPDATE wiki_page SET version = version + 1 WHERE page_id = 1 AND version = $v;
ROLLBACK;
SQL
)
waited=$(echo "$(date +%s.%N) - $start" | bc)
wait
echo "    세션 B 결과: $(echo "$b" | tr '\n' ' ') / 기다린 시간 ${waited}초"
if echo "$b" | grep -q "UPDATE 0"; then ok "B는 A가 끝날 때까지 기다린 뒤 0행(충돌 감지)"; else bad "B가 0행이 아님"; fi
check "version은 한 번만 증가" "$(sql "SELECT version FROM wiki_page WHERE page_id=1")" "$((v+1))"

echo "== TEST-04 같은 파일을 승연·민지가 동시에 업로드 (1,250줄, batch마다 300ms 지연)"
# e2e.sh를 먼저 돌렸으면 이미 가져온 상태이므로 지움 (메시지는 FK CASCADE로 함께 삭제)
psql -q -d "$DB" -c "DELETE FROM import_job WHERE file_name LIKE 'KakaoTalk_정통24_1130%' OR file_name = 'big_50000.txt'"
before=$(sql "SELECT count(*) FROM chat_message WHERE room_id=1")
upload seungyeon "$HERE/KakaoTalk_정통24_1130.txt" a.html > "$TMP/a.code" &
sleep 0.2
upload minji "$HERE/KakaoTalk_정통24_1130.txt" b.html > "$TMP/b.code" &
wait
echo "    승연: $(msg a.html)"
echo "    민지: $(msg b.html)"
check "DONE 작업은 1건" "$(sql "SELECT count(*) FROM import_job WHERE room_id=1 AND file_name LIKE 'KakaoTalk_정통24_1130%' AND status='DONE'")" "1"
check "메시지는 한 번만 들어감" "$(( $(sql "SELECT count(*) FROM chat_message WHERE room_id=1") - before ))" "1213"
if grep -q "이미 가져온 파일입니다" "$TMP/b.html"; then ok "민지는 대기 후 23505 → '이미 가져온 파일'"; else bad "민지 메시지가 예상과 다름"; fi

echo "== TEST-04' 큰 파일을 동시에 업로드 → 5초 넘게 기다리면 lock_timeout(55P03)"
upload seungyeon "$HERE/big_50000.txt" c.html > /dev/null &
sleep 0.5
upload hajun "$HERE/big_50000.txt" d.html > /dev/null
echo "    하준: $(msg d.html)"
if grep -q "다른 사람이 같은 파일을 가져오는 중" "$TMP/d.html"; then ok "하준은 5초 뒤 '가져오는 중' 오류"; else bad "하준 메시지가 예상과 다름"; fi
wait
echo "    승연: $(msg c.html)"
check "큰 파일 DONE 1건" "$(sql "SELECT count(*) FROM import_job WHERE file_name='big_50000.txt' AND status='DONE'")" "1"

echo "== TEST-03 가져오기 도중 DB 연결 끊기 → 전부 롤백"
psql -q -d "$DB" -c "DELETE FROM import_job WHERE file_name='big_50000.txt'"     # 다시 올릴 수 있게 (메시지는 CASCADE)
before=$(sql "SELECT count(*) FROM chat_message")
upload hajun "$HERE/big_50000.txt" e.html > /dev/null &
sleep 3
pid=$(sql "SELECT pid FROM pg_stat_activity WHERE datname='$DBNAME' AND state <> 'idle' AND query LIKE 'INSERT INTO chat_message%' LIMIT 1")
pid=${pid:-$(sql "SELECT pid FROM pg_stat_activity WHERE datname='$DBNAME' AND state = 'idle in transaction' LIMIT 1")}
echo "    가져오기 중인 백엔드 pid=$pid 강제 종료"
sql "SELECT pg_terminate_backend($pid)" > /dev/null
wait
echo "    하준 화면: $(msg e.html)"
check "chat_message 행 수 그대로" "$(sql "SELECT count(*) FROM chat_message")" "$before"
check "RUNNING 작업이 남지 않음" "$(sql "SELECT count(*) FROM import_job WHERE status='RUNNING'")" "0"
upload hajun "$HERE/big_50000.txt" f.html > /dev/null
echo "    다시 올리기: $(msg f.html)"
if grep -q "건을 가져왔습니다" "$TMP/f.html"; then ok "같은 파일을 다시 올리면 정상 가져오기"; else bad "재업로드 실패"; fi
if grep -q "DB 연결이 끊겨 작업을 취소했습니다" "$TMP/e.html"; then ok "끊긴 쪽 화면에 '아무것도 저장 안 됨' 안내"; else bad "끊긴 쪽 안내 메시지 없음"; fi

echo "== TEST-11 교착 상태(deadlock): 두 세션이 문서 1·2를 반대 순서로 잠금"
# 세션 A: 1 → (1초) → 2 / 세션 B: 2 → (1초) → 1. PostgreSQL이 deadlock_timeout 뒤 순환 대기를 찾아
# 한쪽만 40P01로 ROLLBACK시키고 다른 쪽은 COMMIT된다. 앱에서는 TxRetry가 40P01이면 트랜잭션 전체를 다시 실행한다.
v1=$(sql "SELECT version FROM wiki_page WHERE page_id=1"); v2=$(sql "SELECT version FROM wiki_page WHERE page_id=2")
lockpair(){  # $1 먼저 잠글 문서, $2 나중 문서
  psql -d "$DB" -At -v ON_ERROR_STOP=1 2>&1 <<SQL
BEGIN;
UPDATE wiki_page SET version = version + 1 WHERE page_id = $1;
SELECT pg_sleep(1);
UPDATE wiki_page SET version = version + 1 WHERE page_id = $2;
COMMIT;
SQL
}
lockpair 1 2 > "$TMP/dl_a.out" &
sleep 0.2
lockpair 2 1 > "$TMP/dl_b.out" &
wait
dl=$(cat "$TMP/dl_a.out" "$TMP/dl_b.out" | grep -c "deadlock detected")
cm=$(cat "$TMP/dl_a.out" "$TMP/dl_b.out" | grep -c "^COMMIT")
echo "    세션 A: $(grep -o 'deadlock detected\|^COMMIT' "$TMP/dl_a.out" | head -1) / 세션 B: $(grep -o 'deadlock detected\|^COMMIT' "$TMP/dl_b.out" | head -1)"
check "한 세션만 40P01(deadlock detected)로 롤백" "$dl" "1"
check "다른 세션은 COMMIT" "$cm" "1"
check "문서 1·2 version은 COMMIT한 쪽만큼(+1씩) 증가" "$(sql "SELECT version FROM wiki_page WHERE page_id=1")/$(sql "SELECT version FROM wiki_page WHERE page_id=2")" "$((v1+1))/$((v2+1))"

echo "== TEST-11' 잠금 순서 고정(항상 page_id 작은 것부터) → 교착 없이 차례로 처리"
lockpair 1 2 > "$TMP/or_a.out" &
sleep 0.2
lockpair 1 2 > "$TMP/or_b.out" &
wait
check "교착 없음" "$(cat "$TMP/or_a.out" "$TMP/or_b.out" | grep -c "deadlock detected")" "0"
check "두 세션 모두 COMMIT" "$(cat "$TMP/or_a.out" "$TMP/or_b.out" | grep -c "^COMMIT")" "2"
check "문서 1·2 version 각각 +2" "$(sql "SELECT version FROM wiki_page WHERE page_id=1")/$(sql "SELECT version FROM wiki_page WHERE page_id=2")" "$((v1+3))/$((v2+3))"

rm -rf "$TMP"
echo
echo "결과: PASS $PASS, FAIL $FAIL"
[ "$FAIL" -eq 0 ]
