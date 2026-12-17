#!/bin/bash
# 검증 증거 수집 (안내 PPT 7장: 네 시나리오 모두 입력·기대·실제·실행 후 DB 상태를 화면과 질의 결과로)
#   준비: DB를 schema.sql → seed.sql로 새로 만들고, 앱을 IMPORT_BATCH_DELAY_MS=300으로 실행
#   OUT=/tmp/evidence bash tests/evidence.sh > tests/results/evidence-<날짜>.txt
# 출력: 시나리오별 [입력] [실행 전 DB] [앱 응답] [실행 후 DB] 를 psql 표로 찍는다.
#       앱이 돌려준 화면(HTML)은 $OUT/*.html 로 저장 → tests/render_evidence.sh 가 PNG로 만든다.
set -u
BASE=${BASE:-http://localhost:8080}
DB=${DB:-talkwiki}
OUT=${OUT:-/tmp/talkwiki_evidence}
HERE=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
mkdir -p "$OUT"
q()    { echo "  SQL> $1"; psql -d "$DB" -X -P pager=off -P footer=on -c "$1" | sed 's/^/  /'; }
login(){ curl -s -L -c "$TMP/$1" -b "$TMP/$1" -o /dev/null -d "loginId=$1&password=password1" "$BASE/login"; }
# save NAME USER METHOD PATH [curl args] → 응답 HTML을 $OUT/NAME.html 로 (CSS가 보이게 <base> 추가), 상태코드 출력
save() {
  local name=$1 u=$2 m=$3 p=$4; shift 4
  local code
  local r="$TMP/$name.resp"   # 요청마다 다른 파일 (동시 요청이 서로 덮어쓰지 않게)
  if [ "$m" = GET ]; then code=$(curl -s -b "$TMP/$u" -c "$TMP/$u" -o "$r" -w '%{http_code}' "$BASE$p")
  else code=$(curl -s -L -b "$TMP/$u" -c "$TMP/$u" -o "$r" -w '%{http_code}' "$@" "$BASE$p"); fi
  sed "s#<head>#<head><base href=\"$BASE/\">#" "$r" > "$OUT/$name.html"
  local msg; msg=$(grep -o 'class="\(notice\|error\)">[^<]*' "$r" | sed 's/.*">//' | tail -1)
  echo "  앱 응답: HTTP $code${msg:+ / 화면 메시지: \"$msg\"}  (화면: $name.png)"
}
for u in seungyeon minji doyoon hajun seoa; do login $u; done

echo "######## F1 정상 시나리오 (SC-01): 대화 가져오기 → 검색 → 근거 메시지로 문서 작성"
echo "[입력] 승연이 방 1에 tests/KakaoTalk_정통24_1130.txt(1,250줄) 업로드 → 11/20~11/30 '시험 범위' 검색 → 2건 골라 문서 '기말 시험 범위'(ROOM) 작성"
echo "[기대] 한 트랜잭션으로 1,213건 저장, import_job DONE 1건. 문서·이력 v1·근거 2행이 함께 생김"
echo "[실행 전 DB]"
q "SELECT (SELECT count(*) FROM chat_message WHERE room_id=1) AS room1_messages, (SELECT count(*) FROM import_job) AS import_jobs, (SELECT count(*) FROM wiki_page) AS pages, (SELECT count(*) FROM page_revision) AS revisions, (SELECT count(*) FROM page_source) AS sources"
echo "[실제]"
save f1_import seungyeon POST /rooms/1/imports -F "file=@$HERE/KakaoTalk_정통24_1130.txt"
save f1_search seungyeon GET "/rooms/1/messages?from=2026-11-20&to=2026-11-30&q=%EC%8B%9C%ED%97%98%20%EB%B2%94%EC%9C%84"
set -- $(grep -o 'name="sourceMessageIds" value="[0-9]*"' "$OUT/f1_search.html" | head -2 | grep -o '[0-9][0-9]*')
save f1_page seungyeon POST /rooms/1/pages --data-urlencode "title=기말 시험 범위" -d "visibility=ROOM" \
     --data-urlencode "content=12주차까지 (근거: 카톡 공지 2건)" -d "sourceMessageIds=$1" -d "sourceMessageIds=$2"
echo "[실행 후 DB]"
q "SELECT (SELECT count(*) FROM chat_message WHERE room_id=1) AS room1_messages, (SELECT count(*) FROM import_job) AS import_jobs, (SELECT count(*) FROM wiki_page) AS pages, (SELECT count(*) FROM page_revision) AS revisions, (SELECT count(*) FROM page_source) AS sources"
q "SELECT job_id, file_name, status, total_lines, imported_count, (SELECT count(*) FROM chat_message m WHERE m.job_id = j.job_id) AS actual_rows FROM import_job j ORDER BY job_id DESC LIMIT 1"
q "SELECT p.page_id, p.title, p.visibility, p.version, r.version AS rev, u.login_id AS author FROM wiki_page p JOIN page_revision r ON r.page_id = p.page_id JOIN users u ON u.user_id = p.author_id WHERE p.title = '기말 시험 범위'"
q "SELECT s.message_id, m.sender_name, to_char(m.sent_at AT TIME ZONE 'Asia/Seoul', 'MM-DD HH24:MI') AS sent, left(m.content, 30) AS content FROM page_source s JOIN chat_message m USING (message_id) JOIN wiki_page p USING (page_id) WHERE p.title = '기말 시험 범위' ORDER BY m.sent_at"
echo

echo "######## F2 무결성 위반·실패 (TEST-02·07·08·09, DB 직접 위반은 tests/integrity.sh)"
echo "[입력 a] 하준이 1,503번째 줄 시간이 '오후 25:61'인 tests/broken_1503.txt 업로드"
echo "[기대] 전체 ROLLBACK(앞 1,502줄도 없음), 실패 기록만 REQUIRES_NEW로 FAILED 1건"
echo "[실행 전 DB]"
q "SELECT (SELECT count(*) FROM chat_message) AS messages, status, count(*) FROM import_job GROUP BY status ORDER BY status"
echo "[실제]"
save f2_broken hajun POST /rooms/1/imports -F "file=@$HERE/broken_1503.txt"
echo "[실행 후 DB]"
q "SELECT (SELECT count(*) FROM chat_message) AS messages, status, count(*) FROM import_job GROUP BY status ORDER BY status"
q "SELECT job_id, file_name, status, imported_count, error_message FROM import_job WHERE status = 'FAILED' ORDER BY job_id DESC LIMIT 1"
echo "[입력 b] 이미 있는 아이디 seungyeon으로 가입 (UNIQUE users.login_id)"
q "SELECT count(*) AS users FROM users"
save f2_dup_signup anon POST /signup -d "loginId=seungyeon&password=password12&displayName=중복"
q "SELECT count(*) AS users FROM users"
echo "[입력 c] 서아가 방 1에 이미 쓰는 카톡 닉네임 '김민지'로 참여 (UNIQUE room_member(room_id, kakao_name))"
q "SELECT count(*) AS room1_members FROM room_member WHERE room_id = 1"
save f2_dup_nick seoa POST /rooms/join -d "inviteCode=JT24ROOM" --data-urlencode "kakaoName=김민지"
q "SELECT count(*) AS room1_members FROM room_member WHERE room_id = 1"
echo "[입력 d] 방 1 문서에 방 2 메시지를 근거로 연결 (QRY-13 INSERT … SELECT 행 수 불일치 → 전체 ROLLBACK)"
m1=$(psql -d "$DB" -Atc "SELECT min(message_id) FROM chat_message WHERE room_id=1"); m2=$(psql -d "$DB" -Atc "SELECT min(message_id) FROM chat_message WHERE room_id=2")
q "SELECT (SELECT count(*) FROM wiki_page) AS pages, (SELECT count(*) FROM page_revision) AS revisions, (SELECT count(*) FROM page_source) AS sources"
save f2_other_room seungyeon POST /rooms/1/pages --data-urlencode "title=섞인 근거" -d visibility=ROOM -d content=x -d "sourceMessageIds=$m1" -d "sourceMessageIds=$m2"
q "SELECT (SELECT count(*) FROM wiki_page) AS pages, (SELECT count(*) FROM page_revision) AS revisions, (SELECT count(*) FROM page_source) AS sources"
echo

echo "######## F3 동시성 (TEST-01 같은 문서 동시 수정, TEST-04 같은 파일 동시 업로드)"
echo "[입력 a] 민지·도윤이 '회비 안내'(page 1, version 2) 편집 화면을 동시에 열고 민지 → 도윤 순서로 저장"
echo "[기대] 민지만 성공(v3). 도윤은 version 조건 UPDATE가 0행 → 409 충돌 화면(내 글 보존). 이력 v3은 1건"
echo "[실행 전 DB]"
q "SELECT page_id, title, version FROM wiki_page WHERE page_id = 1"
q "SELECT version, u.login_id AS editor, edit_summary FROM page_revision r JOIN users u ON u.user_id = r.editor_id WHERE page_id = 1 ORDER BY version"
echo "[실제]"
curl -s -b "$TMP/minji" -o /dev/null "$BASE/pages/1/edit"; curl -s -b "$TMP/doyoon" -o /dev/null "$BASE/pages/1/edit"
save f3_minji_saved minji POST /pages/1/edit -d expectedVersion=2 --data-urlencode "content=# 회비 안내
- 월 15,000원 (12월부터 인상)
- 계좌: 카뱅 3333-01-1234567" --data-urlencode "summary=금액 변경"
save f3_doyoon_conflict doyoon POST /pages/1/edit -d expectedVersion=2 --data-urlencode "content=# 회비 안내
- 월 12,000원 (11월부터)
- 계좌: 카뱅 3333-01-1234567
- 납부 마감: 매달 10일" -d "summary=마감일 추가"
echo "[실행 후 DB]"
q "SELECT page_id, title, version FROM wiki_page WHERE page_id = 1"
q "SELECT version, u.login_id AS editor, edit_summary FROM page_revision r JOIN users u ON u.user_id = r.editor_id WHERE page_id = 1 ORDER BY version"
echo "[입력 b] 승연·민지가 0.2초 차이로 같은 파일(1,250줄)을 동시에 업로드 (가져오기는 1,000줄마다 0.3초 쉼)"
echo "[기대] 두 번째는 부분 UNIQUE 인덱스에서 대기 → 첫 COMMIT 뒤 23505 → '이미 가져온 파일'. DONE 1건, 메시지 한 번만"
psql -d "$DB" -q -c "DELETE FROM import_job WHERE file_name LIKE 'KakaoTalk_정통24_1130%'"
echo "  (준비: F1에서 가져온 같은 파일 작업을 지움 — 메시지는 FK CASCADE)"
q "SELECT (SELECT count(*) FROM chat_message WHERE room_id=1) AS room1_messages, count(*) FILTER (WHERE status='DONE') AS done_jobs FROM import_job WHERE file_name LIKE 'KakaoTalk_정통24_1130%'"
( save f3_upload_a seungyeon POST /rooms/1/imports -F "file=@$HERE/KakaoTalk_정통24_1130.txt" > "$TMP/ua" ) &
sleep 0.2
( save f3_upload_b minji POST /rooms/1/imports -F "file=@$HERE/KakaoTalk_정통24_1130.txt" > "$TMP/ub" ) &
wait
echo "  승연:"; cat "$TMP/ua"; echo "  민지:"; cat "$TMP/ub"
echo "[실행 후 DB]"
q "SELECT (SELECT count(*) FROM chat_message WHERE room_id=1) AS room1_messages, count(*) FILTER (WHERE status='DONE') AS done_jobs FROM import_job WHERE file_name LIKE 'KakaoTalk_정통24_1130%'"
q "SELECT j.job_id, j.status, j.imported_count, u.login_id AS uploader FROM import_job j JOIN users u ON u.user_id = j.uploaded_by WHERE j.file_name LIKE 'KakaoTalk_정통24_1130%'"
echo "  (psql 두 세션 수준의 같은 검증·교착 상태 TEST-11은 tests/concurrency.sh)"
echo

echo "######## F4 성능 화면 (TEST-12 정렬·페이지 이동 + 실행 계획은 tests/bench_index.sh)"
echo "[입력] 방 1의 2026년 4월 메시지를 보낸 사람순 2쪽으로 조회"
save f4_paging seungyeon GET "/rooms/1/messages?from=2026-04-01&to=2026-04-30&sort=SENDER&page=2"
q "SELECT count(*) AS total, ceil(count(*) / 20.0) AS pages FROM chat_message WHERE room_id = 1 AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09'"
q "SELECT message_id, sender_name, to_char(sent_at AT TIME ZONE 'Asia/Seoul', 'MM-DD HH24:MI') AS sent FROM chat_message WHERE room_id = 1 AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09' ORDER BY sender_name ASC, sent_at DESC, message_id DESC LIMIT 5 OFFSET 20"
echo "  (화면 2쪽의 첫 5개와 위 SQL OFFSET 20의 첫 5개가 같아야 함)"
echo "  화면 2쪽 첫 5개 message_id: $(grep -o 'name="sourceMessageIds" value="[0-9]*"' "$OUT/f4_paging.html" | head -5 | grep -o '[0-9][0-9]*' | tr '\n' ' ')"

rm -rf "$TMP"
