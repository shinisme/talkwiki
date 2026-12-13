-- TalkWiki 초기(가짜) 데이터. 실제 개인 대화는 쓰지 않음.
-- 실행: psql -d talkwiki -f db/seed.sql   (schema.sql 다음)
-- 모든 계정 비밀번호: password1  (BCrypt 해시로 저장)

CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- seed에서 BCrypt 해시를 만들 때만 사용

BEGIN;

INSERT INTO users (login_id, password_hash, display_name) VALUES
  ('seungyeon', crypt('password1', gen_salt('bf', 10)), '승연'),
  ('minji',     crypt('password1', gen_salt('bf', 10)), '민지'),
  ('doyoon',    crypt('password1', gen_salt('bf', 10)), '도윤'),
  ('hajun',     crypt('password1', gen_salt('bf', 10)), '하준'),
  ('seoa',      crypt('password1', gen_salt('bf', 10)), '서아');

-- 승연-민지 친구, 승연-도윤 친구, 민지-하준 친구 요청 중
INSERT INTO friendship (user_a_id, user_b_id, requested_by, status, accepted_at) VALUES
  (1, 2, 1, 'ACCEPTED', now() - interval '30 days'),
  (1, 3, 3, 'ACCEPTED', now() - interval '20 days'),
  (2, 4, 4, 'PENDING',  NULL);

INSERT INTO chat_room (name, invite_code, created_by) VALUES
  ('정통 24학번 동기방', 'JT24ROOM', 1),
  ('UMC 안드 스터디',    'UMCAND01', 2);

INSERT INTO room_member (room_id, user_id, role, kakao_name) VALUES
  (1, 1, 'OWNER',  '신승연'),
  (1, 2, 'MEMBER', '김민지'),
  (1, 3, 'MEMBER', '이도윤'),
  (1, 4, 'MEMBER', '박하준'),
  (2, 2, 'OWNER',  '김민지'),
  (2, 1, 'MEMBER', '신승연'),
  (2, 5, 'MEMBER', '최서아');

-- 이미 끝난 가져오기 작업 2건
INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash, status,
                        total_lines, imported_count, started_at, finished_at) VALUES
  (1, 1, 'KakaoTalk_정통24_2026.txt', encode(sha256('seed-room1'), 'hex'), 'DONE',
   20000, 20000, now() - interval '2 days', now() - interval '2 days' + interval '8 seconds'),
  (2, 2, 'KakaoTalk_UMC안드.txt',     encode(sha256('seed-room2'), 'hex'), 'DONE',
   2000, 2000, now() - interval '1 day', now() - interval '1 day' + interval '1 second');

-- 방 1: 메시지 20,000건 (2026-03-01부터 약 20분 간격, 인덱스 전후 EXPLAIN 비교용)
INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content)
SELECT 1, 1, g,
       timestamptz '2026-03-01 09:00+09' + (g * interval '19 minutes'),
       (ARRAY['신승연','김민지','이도윤','박하준','정유나'])[1 + g % 5],   -- 정유나: 앱 미가입 멤버
       CASE g % 50
         WHEN 0  THEN '[공지] 이번 달 회비 ' || (10000 + (g % 7) * 1000) || '원 카뱅 3333-01-1234567로 보내주세요'
         WHEN 7  THEN '과제 링크 https://eclass.example.ac.kr/assign/' || g
         WHEN 13 THEN 'MT 장소 후보: 가평 펜션 ' || (g % 9) || '번'
         WHEN 21 THEN '시험 범위 ' || (g % 12 + 1) || '주차까지래'
         ELSE (ARRAY['ㅋㅋㅋㅋ','오늘 수업 휴강인가요?','점심 뭐 먹지','넵 확인했습니다',
                     '내일 몇 시에 만나?','사진 보냈어요','고생하셨습니다','ㅇㅋ'])[1 + g % 8]
       END
FROM generate_series(1, 20000) AS g;

-- 방 2: 메시지 2,000건
INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content)
SELECT 2, 2, g,
       timestamptz '2026-09-01 20:00+09' + (g * interval '1 hour'),
       (ARRAY['김민지','신승연','최서아'])[1 + g % 3],
       CASE g % 20
         WHEN 0 THEN '[스터디] ' || (g / 20) || '주차 발표자: ' || (ARRAY['민지','승연','서아'])[1 + g % 3]
         WHEN 5 THEN '노션 링크 https://notion.example.com/umc-' || g
         ELSE (ARRAY['코드 리뷰 부탁드려요','PR 올렸습니다','빌드 깨졌어요 ㅠ','확인!'])[1 + g % 4]
       END
FROM generate_series(1, 2000) AS g;

-- 위키 문서 3개 + 이력
INSERT INTO wiki_page (room_id, title, author_id, visibility, version) VALUES
  (1, '회비 안내',     1, 'ROOM',    2),
  (1, 'MT 준비물',     2, 'FRIENDS', 1),
  (1, '내 과제 메모',  1, 'PRIVATE', 1);

INSERT INTO page_revision (page_id, version, content, editor_id, edit_summary, created_at) VALUES
  (1, 1, E'# 회비 안내\n- 월 10,000원\n- 계좌: 카뱅 3333-01-1234567', 1, '처음 작성', now() - interval '1 day'),
  (1, 2, E'# 회비 안내\n- 월 12,000원 (11월부터)\n- 계좌: 카뱅 3333-01-1234567', 2, '금액 변경', now() - interval '3 hours'),
  (2, 1, E'# MT 준비물\n- 수건, 세면도구\n- 보드게임', 2, '처음 작성', now() - interval '5 hours'),
  (3, 1, E'# 데베체 과제\n- 11/30 문서 1차\n- 12/18 시연', 1, '처음 작성', now() - interval '2 hours');

-- '회비 안내' 문서의 출처: 회비 공지 메시지 3개
INSERT INTO page_source (page_id, message_id, added_by)
SELECT 1, message_id, 1
FROM chat_message
WHERE room_id = 1 AND content LIKE '[공지] 이번 달 회비%'
ORDER BY sent_at DESC
LIMIT 3;

COMMIT;

ANALYZE;   -- 대량 입력 뒤 통계 갱신 (EXPLAIN 결과가 정확하도록)
