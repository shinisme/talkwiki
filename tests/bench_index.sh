#!/bin/bash
# TEST-06 (REQ-12) 인덱스 전후 QRY-22(메시지 검색 1쪽) 실행 계획·시간 비교
#   bash tests/bench_index.sh            → seed 그대로(방 1 메시지 약 2만 건)
#   EXTRA=200000 bash tests/bench_index.sh → 가짜 메시지 20만 건을 더 넣은 상태로 비교
# 모든 작업은 BEGIN … ROLLBACK 안에서 한다(DROP INDEX·대량 INSERT도 PostgreSQL에서는 롤백됨) → DB는 그대로.
# 교수님 기준: 한 번 측정이 아니라 ANALYZE 후 5회 평균 + 실행 계획 변화로 비교.
set -eu
DB=${DB:-talkwiki}
RUNS=${RUNS:-5}
EXTRA=${EXTRA:-0}

QRY22="SELECT message_id, sent_at, sender_name, content
FROM chat_message
WHERE room_id = 1
  AND sent_at >= '2026-04-01 00:00+09' AND sent_at < '2026-05-01 00:00+09'
  AND content ILIKE '%' || '회비' || '%'
ORDER BY sent_at DESC, message_id DESC
LIMIT 20 OFFSET 0"   # 앱의 QRY-22 (최신순 1쪽, 페이지당 20건)과 같은 모양

extra_sql=""
if [ "$EXTRA" -gt 0 ]; then
  extra_sql="INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash, status, total_lines, imported_count)
VALUES (1, 1, 'bench.txt', encode(sha256('bench-$EXTRA'), 'hex'), 'DONE', $EXTRA, $EXTRA);
INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content)
SELECT 1, currval('import_job_job_id_seq'), g,
       timestamptz '2025-01-01 00:00+09' + (g * interval '3 minutes'),
       (ARRAY['신승연','김민지','이도윤','박하준'])[1 + g % 4],
       CASE WHEN g % 40 = 0 THEN '[공지] 회비 ' || g || '원' ELSE '잡담 메시지 ' || g END
FROM generate_series(1, $EXTRA) g;"
fi

run() {   # $1 = 'before' | 'after'
  local drop=""
  [ "$1" = before ] && drop="DROP INDEX idx_chat_message_room_sent; DROP INDEX idx_chat_message_content_trgm;"
  local body=""
  for i in $(seq 1 "$RUNS"); do body="$body
EXPLAIN (ANALYZE, BUFFERS, FORMAT TEXT) $QRY22;"; done
  psql -d "$DB" -X -q -At <<SQL
BEGIN;
$extra_sql
$drop
ANALYZE chat_message;
$body
ROLLBACK;
SQL
}

total=$(psql -d "$DB" -Atc "SELECT count(*) FROM chat_message WHERE room_id = 1")
echo "방 1 메시지: ${total}건 (+ 측정용 가짜 ${EXTRA}건), 각 ${RUNS}회 측정"
for phase in before after; do
  out=$(run $phase)
  plan=$(echo "$out" | grep -m1 -oE '(Seq Scan|Index Scan|Index Only Scan|Bitmap Index Scan|Bitmap Heap Scan) (Backward )?(using [a-z_]+ )?on [a-z_]+( using [a-z_]+)?' | head -1)
  scans=$(echo "$out" | grep -oE '(Parallel Seq Scan|Seq Scan|Incremental Sort|Bitmap Index Scan on [a-z_]+|Index Scan( Backward)? using [a-z_]+)' | sort -u | tr '\n' ',' | sed 's/,$//')
  times=$(echo "$out" | grep -oE 'Execution Time: [0-9.]+' | awk '{print $3}')
  avg=$(echo "$times" | awk '{s+=$1} END {printf "%.3f", s/NR}')
  label=$([ $phase = before ] && echo "인덱스 없음" || echo "인덱스 있음")
  echo
  echo "[${label}] 실행 계획 노드: $scans"
  echo "  회차별(ms): $(echo $times)"
  echo "  평균(ms):   $avg"
  [ "$phase" = before ] && b=$avg || a=$avg
  if [ "$phase" = after ]; then
    echo
    echo "$out" | awk 'BEGIN{n=0} /^Limit/{n++} n==1' | head -25 > /tmp/talkwiki_plan_after.txt
  fi
done
echo
echo "평균 비교: 인덱스 없음 ${b} ms → 인덱스 있음 ${a} ms ($(echo "$b $a" | awk '{printf "%.1f", $1/$2}')배)"
echo "(인덱스 있음 실행 계획 전문: /tmp/talkwiki_plan_after.txt)"
