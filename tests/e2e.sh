#!/bin/bash
# TalkWiki 시나리오 자동 점검 (SC-01~04, TEST-01·02·04·05·07·08·09·10·12)
# 준비: DB를 schema.sql → seed.sql로 새로 만들고(bash tests/reset_db.sh), 앱을 실행한 상태(./gradlew bootRun)
#   bash tests/e2e.sh            (BASE, DB 환경변수로 대상 변경 가능)
set -u
BASE=${BASE:-http://localhost:8080}
DB=${DB:-talkwiki}
HERE=$(cd "$(dirname "$0")" && pwd)
TMP=$(mktemp -d)
PASS=0; FAIL=0

ok()   { PASS=$((PASS+1)); printf '  \033[32mPASS\033[0m %s\n' "$1"; }
bad()  { FAIL=$((FAIL+1)); printf '  \033[31mFAIL\033[0m %s\n' "$1"; }
check(){ if [ "$2" = "$3" ]; then ok "$1 ($2)"; else bad "$1 (기대 $3, 실제 $2)"; fi; }
has()  { if grep -q -- "$2" "$3"; then ok "$1"; else bad "$1 — '$2' 없음"; fi; }
sql()  { psql -d "$DB" -Atc "$1"; }
login(){ curl -s -L -c "$TMP/$1" -b "$TMP/$1" -o /dev/null -d "loginId=$1&password=password1" "$BASE/login"; }
# get USER PATH → 본문은 $TMP/out, 상태코드 출력
get()  { curl -s -b "$TMP/$1" -c "$TMP/$1" -o "$TMP/out" -w '%{http_code}' "$BASE$2"; }
# post USER PATH [curl args...] → 리다이렉트 따라감, 본문 $TMP/out, 최종 상태코드 출력
post() { local u=$1 p=$2; shift 2; curl -s -L -b "$TMP/$u" -c "$TMP/$u" -o "$TMP/out" -w '%{http_code}' "$@" "$BASE$p"; }

for u in seungyeon minji doyoon hajun seoa; do login $u; done

echo "== TEST-07 로그인·가입 입력 검증 (REQ-01, REQ-11)"
code=$(curl -s -o "$TMP/out" -w '%{http_code}' --data-urlencode "loginId=' OR '1'='1" -d "password=x" "$BASE/login")
has "SQL 인젝션 아이디로 로그인 실패" "아이디 또는 비밀번호가 올바르지 않습니다" "$TMP/out"
curl -s -o "$TMP/out" -d "loginId=seungyeon&password=password12&displayName=중복" "$BASE/signup"
has "중복 아이디 가입 거부" "이미 쓰는 아이디입니다" "$TMP/out"
check "password_hash가 BCrypt(\$2a\$)" "$(sql "SELECT count(*) FROM users WHERE password_hash NOT LIKE '\$2a\$%'")" "0"

echo "== SC-01 대화 가져오기 → 검색 → 문서 작성"
before=$(sql "SELECT count(*) FROM chat_message WHERE room_id=1")
post seungyeon /rooms/1/imports -F "file=@$HERE/KakaoTalk_정통24_1130.txt" >/dev/null
has "가져오기 성공 메시지" "건을 가져왔습니다" "$TMP/out"
added=$(sql "SELECT imported_count FROM import_job WHERE room_id=1 AND status='DONE' ORDER BY job_id DESC LIMIT 1")
check "import_job DONE의 imported_count = 실제 추가 행 수" "$(( $(sql "SELECT count(*) FROM chat_message WHERE room_id=1") - before ))" "$added"
get seungyeon "/rooms/1/messages?from=2026-11-20&to=2026-11-30&q=%EC%8B%9C%ED%97%98%20%EB%B2%94%EC%9C%84" >/dev/null
ids=$(grep -o 'name="sourceMessageIds" value="[0-9]*"' "$TMP/out" | head -2 | grep -o '[0-9]*' | tr '\n' ' ')
set -- $ids
check "검색 결과에서 근거 메시지 2개 고름" "$#" "2"
post seungyeon /rooms/1/pages --data-urlencode "title=기말 시험 범위" -d "visibility=ROOM" \
     --data-urlencode "content=12주차까지" -d "sourceMessageIds=$1" -d "sourceMessageIds=$2" >/dev/null
has "문서 생성" "문서를 만들었습니다" "$TMP/out"
newpage=$(sql "SELECT page_id FROM wiki_page WHERE title='기말 시험 범위'")
check "새 문서 page_source 2행" "$(sql "SELECT count(*) FROM page_source WHERE page_id=$newpage")" "2"
check "새 문서 page_revision 1행(v1)" "$(sql "SELECT count(*) FROM page_revision WHERE page_id=$newpage AND version=1")" "1"
get doyoon /rooms/1 >/dev/null; has "다른 멤버(도윤) 문서 목록에 보임" "기말 시험 범위" "$TMP/out"

echo "== TEST-04 같은 파일 다시 가져오기 (REQ-04)"
post hajun /rooms/1/imports -F "file=@$HERE/KakaoTalk_정통24_1130.txt" >/dev/null
has "이미 가져온 파일 오류" "이미 가져온 파일입니다" "$TMP/out"
check "같은 파일 DONE 작업은 1건" "$(sql "SELECT count(*) FROM import_job WHERE room_id=1 AND file_name LIKE 'KakaoTalk_정통24_1130%' AND status='DONE'")" "1"

echo "== TEST-02 / SC-03(a) 1503번째 줄이 깨진 파일 (REQ-03)"
before=$(sql "SELECT count(*) FROM chat_message WHERE room_id=1")
post hajun /rooms/1/imports -F "file=@$HERE/broken_1503.txt" >/dev/null
has "줄 번호가 들어간 오류" "1503번째 줄 시간 형식 오류: 오후 25:61" "$TMP/out"
check "chat_message 행 수 변화 없음(앞 1,502줄도 롤백)" "$(sql "SELECT count(*) FROM chat_message WHERE room_id=1")" "$before"
check "import_job에 FAILED 1건 기록(REQUIRES_NEW)" "$(sql "SELECT status FROM import_job ORDER BY job_id DESC LIMIT 1")" "FAILED"
check "RUNNING 작업이 남지 않음" "$(sql "SELECT count(*) FROM import_job WHERE status='RUNNING'")" "0"

echo "== TEST-01 / SC-02 같은 문서 동시 수정 (REQ-06)"
get minji /pages/1/edit >/dev/null; grep -q 'name="expectedVersion" value="2"' "$TMP/out" && ok "민지 편집 화면 version 2" || bad "민지 편집 화면 version 2"
get doyoon /pages/1/edit >/dev/null; grep -q 'name="expectedVersion" value="2"' "$TMP/out" && ok "도윤 편집 화면 version 2" || bad "도윤 편집 화면 version 2"
post minji /pages/1/edit -d expectedVersion=2 --data-urlencode "content=월 15,000원" --data-urlencode "summary=금액 변경" >/dev/null
has "민지 저장 성공(v3)" "저장했습니다. (버전 3)" "$TMP/out"
code=$(post doyoon /pages/1/edit -d expectedVersion=2 --data-urlencode "content=계좌 변경본" -d "summary=계좌")
check "도윤 저장은 409" "$code" "409"
has "충돌 메시지에 먼저 고친 사람과 버전" "민지님이 먼저 수정했습니다 (버전 3)" "$TMP/out"
has "충돌 화면에 내가 쓴 내용 보존" "계좌 변경본" "$TMP/out"
check "page_revision version 3은 1건뿐" "$(sql "SELECT count(*) FROM page_revision WHERE page_id=1 AND version=3")" "1"
post doyoon /pages/1/edit -d expectedVersion=3 --data-urlencode "content=월 15,000원 / 계좌 변경" -d "summary=계좌" >/dev/null
has "도윤 다시 저장(v4)" "저장했습니다. (버전 4)" "$TMP/out"

echo "== TEST-05 / SC-04 친구 공개 문서 권한 (REQ-07, REQ-08)"
check "승연(민지 친구) /pages/2" "$(get seungyeon /pages/2)" "200"
check "하준(요청 PENDING) /pages/2 → 404" "$(get hajun /pages/2)" "404"
check "서아(방 멤버 아님) /pages/2 → 404" "$(get seoa /pages/2)" "404"
get hajun /rooms/1 >/dev/null; if grep -q "MT 준비물" "$TMP/out"; then bad "하준 목록에 MT 준비물이 보임"; else ok "하준 문서 목록에 안 보임"; fi
post minji /friends/4/accept -d "" >/dev/null; has "민지가 하준 요청 수락" "친구가 되었습니다" "$TMP/out"
check "수락 후 하준 /pages/2" "$(get hajun /pages/2)" "200"
code=$(post hajun /pages/2/visibility -d visibility=ROOM)
check "작성자가 아닌 하준의 공개 범위 변경 → 403" "$code" "403"
check "공개 범위 그대로 FRIENDS" "$(sql "SELECT visibility FROM wiki_page WHERE page_id=2")" "FRIENDS"

echo "== TEST-08 잘못된 참여 (REQ-02)"
n=$(sql "SELECT count(*) FROM room_member")
post seoa /rooms/join -d inviteCode=JT24ROOM --data-urlencode "kakaoName=김민지" >/dev/null
has "이미 쓰는 카톡 닉네임" "이미 쓰는 카톡 닉네임입니다" "$TMP/out"
post seoa /rooms/join -d inviteCode=XXXXXXXX -d kakaoName=최서아 >/dev/null
has "없는 초대 코드" "방을 찾을 수 없습니다" "$TMP/out"
check "room_member 행 수 변화 없음" "$(sql "SELECT count(*) FROM room_member")" "$n"

echo "== TEST-09 다른 방 메시지를 근거로 연결 (REQ-05)"
room2msg=$(sql "SELECT min(message_id) FROM chat_message WHERE room_id=2")
room1msg=$(sql "SELECT min(message_id) FROM chat_message WHERE room_id=1")
p=$(sql "SELECT count(*) FROM wiki_page"); r=$(sql "SELECT count(*) FROM page_revision"); s=$(sql "SELECT count(*) FROM page_source")
code=$(post seungyeon /rooms/1/pages --data-urlencode "title=섞인 근거" -d visibility=ROOM -d content=x \
       -d "sourceMessageIds=$room1msg" -d "sourceMessageIds=$room2msg")
check "작성 실패 400" "$code" "400"
has "다른 방 메시지 오류" "이 방의 메시지가 아닙니다" "$TMP/out"
check "wiki_page·page_revision·page_source 모두 그대로" \
      "$(sql "SELECT count(*) FROM wiki_page")/$(sql "SELECT count(*) FROM page_revision")/$(sql "SELECT count(*) FROM page_source")" "$p/$r/$s"

echo "== 방 멤버가 아니면 방·통계 접근 거부"
check "서아 /rooms/1 → 403" "$(get seoa /rooms/1)" "403"
check "서아 /rooms/1/stats → 403" "$(get seoa /rooms/1/stats)" "403"

echo "== TEST-12 메시지 검색 정렬·페이지 이동 (REQ-09, QRY-22·33)"
# 방 1의 2026년 4월 메시지 전체(키워드 없음)를 20건씩. 화면의 메시지 번호 목록을 같은 조건의 SQL 결과와 그대로 비교한다.
W="room_id=1 AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09'"
R="/rooms/1/messages?from=2026-04-01&to=2026-04-30"
total=$(sql "SELECT count(*) FROM chat_message WHERE $W")
pages=$(( (total + 19) / 20 ))
ids_on_page(){ grep -o 'name="sourceMessageIds" value="[0-9]*"' "$TMP/out" | grep -o '[0-9][0-9]*' | tr '\n' ' ' | sed 's/ $//'; }
same(){ if [ -n "$2" ] && [ "$2" = "$3" ]; then ok "$1 ($(echo $2 | wc -w | tr -d ' ')개 일치, 첫 번호 ${2%% *})"; else bad "$1 (기대 [$3], 실제 [$2])"; fi; }
ids_sql(){ sql "SELECT message_id FROM chat_message WHERE $W ORDER BY $1 LIMIT 20 OFFSET $2" | tr '\n' ' ' | sed 's/ $//'; }
get seungyeon "$R&sort=NEWEST&page=1" >/dev/null; p1=$(ids_on_page)
has "결과 건수·범위·정렬·쪽 표시" "결과 $(python3 -c "print(f'{$total:,}')")건 중 1–20 · 최신순 · 1 / ${pages}쪽" "$TMP/out"
same "최신순 1쪽 = SQL ORDER BY sent_at DESC, message_id DESC LIMIT 20" "$p1" "$(ids_sql 'sent_at DESC, message_id DESC' 0)"
get seungyeon "$R&sort=NEWEST&page=2" >/dev/null; p2=$(ids_on_page)
same "최신순 2쪽 = SQL OFFSET 20" "$p2" "$(ids_sql 'sent_at DESC, message_id DESC' 20)"
check "1쪽과 2쪽에 겹치는 메시지 없음" "$(echo $p1 $p2 | tr ' ' '\n' | sort | uniq -d | wc -l | tr -d ' ')" "0"
get seungyeon "$R&sort=OLDEST&page=1" >/dev/null
same "오래된순 1쪽 = SQL ORDER BY sent_at ASC, message_id ASC" "$(ids_on_page)" "$(ids_sql 'sent_at ASC, message_id ASC' 0)"
has "다음 쪽 링크가 정렬을 유지" "sort=OLDEST&amp;page=2" "$TMP/out"
get seungyeon "$R&sort=SENDER&page=3" >/dev/null
same "보낸 사람순 3쪽 = SQL ORDER BY sender_name, sent_at DESC OFFSET 40" "$(ids_on_page)" "$(ids_sql 'sender_name ASC, sent_at DESC, message_id DESC' 40)"
get seungyeon "$R&sort=NEWEST&page=$pages" >/dev/null
check "마지막 쪽 행 수 = 전체 - 앞쪽들" "$(ids_on_page | wc -w | tr -d ' ')" "$(( total - (pages - 1) * 20 ))"
get seungyeon "$R&sort=NEWEST&page=9999" >/dev/null
has "범위 밖 쪽 번호는 마지막 쪽으로" "· ${pages} / ${pages}쪽" "$TMP/out"
users_before=$(sql "SELECT count(*) FROM users")
code=$(get seungyeon "$R&sort=sent_at%3BDROP%20TABLE%20users--&page=1")
check "정렬값에 SQL을 넣어도 200(허용 목록만 사용)" "$code" "200"
same "그때 결과는 기본 최신순" "$(ids_on_page)" "$p1"
check "users 테이블 그대로" "$(sql "SELECT count(*) FROM users")" "$users_before"

echo "== TEST-10 통계 일치 (REQ-10)"
get seungyeon /rooms/1/stats >/dev/null
has "보낸 사람별 합계 = 월별 합계" "✓ 일치" "$TMP/out"

rm -rf "$TMP"
echo
echo "결과: PASS $PASS, FAIL $FAIL"
[ "$FAIL" -eq 0 ]
