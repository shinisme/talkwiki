#!/bin/bash
# TEST-10 재현 절차: 빈 DB에서 스키마·초기 데이터 다시 만들기
set -e
DB=${DB:-talkwiki}
cd "$(dirname "$0")/.."
dropdb --if-exists --force "$DB"   # 앱이 연결 중이어도 끊고 삭제
createdb "$DB"
psql -q -v ON_ERROR_STOP=1 -d "$DB" -f db/schema.sql
psql -q -v ON_ERROR_STOP=1 -d "$DB" -f db/seed.sql
psql -d "$DB" -Atc "SELECT 'users '||count(*) FROM users UNION ALL SELECT 'chat_room '||count(*) FROM chat_room UNION ALL SELECT 'chat_message '||count(*) FROM chat_message"
