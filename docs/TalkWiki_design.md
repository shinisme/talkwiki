# 설계 문서 — TalkWiki (v3, 2026-12-17)

> 기획·설계 근거를 한 곳에 모은 문서. 안내 PPT의 공통 요구사항 E1·E3·E4·E5·E6·E9·E20에 맞춰 적었다.
> 기준 소스: [`db/schema.sql`](../db/schema.sql) (테이블 9개), 질의 원문: [`docs/TalkWiki_spec.xlsx`](TalkWiki_spec.xlsx) Query 시트 (QRY-01 ~ QRY-33).
> ERD 그림: [`docs/TalkWiki_erd.pdf`](TalkWiki_erd.pdf) (v3, 카디널리티·선택성 표기). 시나리오: [`docs/TalkWiki_user-scenario.md`](TalkWiki_user-scenario.md).

목차
1. [문제 정의 (E1)](#1-문제-정의-e1)
2. [사용자 역할·핵심 시나리오·업무 규칙 (E3)](#2-사용자-역할핵심-시나리오업무-규칙-e3)
3. [관계 스키마와 관계의 카디널리티·선택성 (E4)](#3-관계-스키마와-관계의-카디널리티선택성-e4)
4. [정규화: 함수 종속과 3NF 근거, 비정규화 (E5)](#4-정규화-함수-종속과-3nf-근거-비정규화-e5)
5. [데이터 사전 (E6)](#5-데이터-사전-e6)
6. [대표 SQL 분류: JOIN·집계·서브쿼리/CTE (E9)](#6-대표-sql-분류-join집계서브쿼리cte-e9)
7. [주요 기능의 실제 SQL과 트랜잭션 경계 (E20)](#7-주요-기능의-실제-sql과-트랜잭션-경계-e20)

---

## 1. 문제 정의 (E1)

| 항목 | 내용 |
|---|---|
| 대상과 문제 | 수업·동아리·스터디 단톡방에서 회비나 시험 범위가 다른 메시지 사이에 묻히면, 멤버가 이미 답한 질문을 다시 올리거나 같은 정보를 다시 찾아야 한다. |
| 기존 대안 | **카카오톡 검색·공지**는 별도 도구 없이 원문을 찾거나 중요한 내용을 공유하기 쉽다. 여러 대화에 흩어진 근거를 모아 주제별 문서로 유지하려면 별도로 정리해야 한다. **수동 위키·노션**은 문서를 주제별로 정리하고 함께 편집하기 쉽지만, 대화 내용과 원문 출처를 사람이 직접 옮기고 갱신해야 한다. |
| TalkWiki의 접근 | 카카오톡에서 내보낸 대화 txt를 가져와 방·기간·키워드로 검색하고, 위키 문서에 선택한 원문 메시지를 근거로 연결한다. 방 멤버와 친구 관계에 따라 나만/친구/방 전체 공개 범위를 적용하고, 문서 버전과 수정 이력으로 동시 편집 충돌을 처리한다. |
| 왜 DB인가 | ① 동시 수정 갱신 손실 방지(낙관적 잠금) ② 수만 줄 가져오기의 전부 아니면 전무(트랜잭션 롤백) ③ 매 조회마다 멤버·친구 관계로 권한 검사(JOIN·EXISTS) ④ 방·기간·키워드 검색과 통계(인덱스·집계) |

## 2. 사용자 역할·핵심 시나리오·업무 규칙 (E3)

### 2.1 사용자 역할 (5종)

| 역할 | 판별 방법 (DB) | 할 수 있는 일 | 막히는 일 (검사 위치) |
|---|---|---|---|
| 비회원 | 세션 없음 | 가입·로그인 | 그 밖의 모든 화면 → 로그인으로 이동 (`WebConfig` 인터셉터) |
| 방 멤버 | `room_member(room_id, user_id)` 행 존재, `role='MEMBER'` | 방 메시지 가져오기·검색, 문서 작성·수정, 통계 | 다른 방의 모든 데이터 → 403 (QRY-21 0행) |
| 방장 | 같은 행의 `role='OWNER'` (방을 만든 사람, FUNC-03 트랜잭션에서 생성) | 방 멤버 권한 + 초대 코드 공유 | – |
| 문서 작성자 | `wiki_page.author_id = 나` | 자기 문서의 공개 범위 변경, PRIVATE 문서 열람 | 남의 문서 공개 범위 변경 → 403 (QRY-18 0행) |
| 친구 | `friendship(LEAST, GREATEST)` 행이 `status='ACCEPTED'` | 같은 방 친구의 FRIENDS 문서 열람·수정 | 친구가 아닌 멤버는 FRIENDS 문서가 목록에도 없고 주소로 열어도 404 (QRY-14·17 EXISTS) |

### 2.2 핵심 시나리오 (5개 — SC-01~04의 자세한 흐름은 user-scenario 3장, SC-05는 v3 추가: 화면은 검증 보고서 4.6)

| ID | 시나리오 | 종류 | 관련 요구사항 | 검증 테스트 |
|---|---|---|---|---|
| SC-01 | 대화를 가져와 검색하고 근거 메시지를 단 '시험 범위' 문서 만들기 | 정상 | REQ-01~05, 09 | TEST-09, TEST-12, `tests/e2e.sh` |
| SC-02 | 두 사람이 같은 문서를 동시에 수정 (낙관적 잠금) | 동시성 | REQ-06 | TEST-01 |
| SC-03 | 가져오기 도중 잘못된 줄·연결 끊김·같은 파일 중복 업로드 | 잘못된 입력·실행 중 중단 | REQ-03, 04 | TEST-02, 03, 04 |
| SC-04 | 친구 공개 문서를 친구가 아닌 멤버가 열기 | 권한 | REQ-07, 08 | TEST-05 |
| SC-05 | 방 통계(보낸 사람별·월별)와 메시지 검색 정렬·페이지 이동 | 조회·보고서 | REQ-09, 10, 12 | TEST-06, TEST-10, TEST-12 |

### 2.3 업무 규칙 (12개)

| ID | 규칙 | 강제하는 곳 |
|---|---|---|
| BR-01 | 로그인 아이디는 전체에서 유일하고 영소문자·숫자·`_` 4~30자 | `users.login_id` UNIQUE + CHECK ([schema.sql:14-15](../db/schema.sql#L14-L15)) |
| BR-02 | 비밀번호는 원문을 저장하지 않고 BCrypt 해시만 저장 | `UserService.signUp` ([UserService.java:23-28](../src/main/java/com/talkwiki/user/UserService.java#L23-L28)) |
| BR-03 | 방을 만든 사람은 그 방의 방장(OWNER)이 된다. 방과 방장 행은 함께 생기거나 함께 안 생긴다 | FUNC-03 한 트랜잭션 ([RoomService.java:31-40](../src/main/java/com/talkwiki/room/RoomService.java#L31-L40)) |
| BR-04 | 한 방에 같은 사용자는 한 번, 같은 카톡 닉네임도 한 번만 등록된다 | `room_member` UNIQUE(room_id, user_id), UNIQUE(room_id, kakao_name) ([schema.sql:55-56](../db/schema.sql#L55-L56)) |
| BR-05 | 가져오기는 전부 아니면 전무: 한 줄이라도 틀리거나 중간에 끊기면 메시지 0건, 실패는 FAILED로 기록 | `doImport` @Transactional + `recordImportFailure` REQUIRES_NEW ([ImportService.java:101-135](../src/main/java/com/talkwiki/imports/ImportService.java#L101-L135)) |
| BR-06 | 한 방에 같은 파일(SHA-256)은 실패하지 않은 가져오기가 하나만 | 부분 UNIQUE 인덱스 `uq_import_job_room_file` ([schema.sql:79-80](../db/schema.sql#L79-L80)) |
| BR-07 | 메시지의 방은 그 메시지를 가져온 작업의 방과 같다 | 복합 FK (job_id, room_id) → import_job ([schema.sql:94](../db/schema.sql#L94)) |
| BR-08 | 문서 제목은 방 안에서 유일 | `wiki_page` UNIQUE(room_id, title) ([schema.sql:109](../db/schema.sql#L109)) |
| BR-09 | 문서를 고칠 때마다 버전이 1씩 오르고 이전 내용은 이력으로 남는다. 같은 버전을 보고 동시에 저장하면 먼저 저장한 쪽만 반영 | QRY-15 `WHERE version = :expectedVersion` + `page_revision` UNIQUE(page_id, version) ([WikiService.java:67-91](../src/main/java/com/talkwiki/wiki/WikiService.java#L67-L91), [schema.sql:122](../db/schema.sql#L122)) |
| BR-10 | 문서의 근거 메시지는 같은 방 메시지만 연결된다 | QRY-13 `INSERT … SELECT … WHERE m.room_id = :roomId` + 연결 수 검사 ([WikiService.java:50-58](../src/main/java/com/talkwiki/wiki/WikiService.java#L50-L58)) |
| BR-11 | 공개 범위: PRIVATE=작성자만, FRIENDS=작성자+친구인 방 멤버, ROOM=방 멤버 모두. 공개 범위는 작성자만 바꾼다 | CHECK ([schema.sql:105-106](../db/schema.sql#L105-L106)) + QRY-14/17 EXISTS + QRY-18 `AND author_id = :userId` |
| BR-12 | 친구 관계는 한 쌍에 한 행, 수락 시각은 수락됐을 때만 있다 | `friendship` PK(user_a_id, user_b_id) + CHECK(a<b), CHECK(status·accepted_at) ([schema.sql:30-33](../db/schema.sql#L30-L33)) |

## 3. 관계 스키마와 관계의 카디널리티·선택성 (E4)

핵심 테이블 9개 (권장 6개 이상). ERD 그림은 [`TalkWiki_erd.pdf`](TalkWiki_erd.pdf) (v3, 1쪽 ERD · 2쪽 관계표 · 3쪽 관계 스키마).

### 3.1 관계 스키마 (텍스트 표기)

표기: **굵게** = 기본키(PK), `{UK}` = 후보키(UNIQUE), `→ 테이블(컬럼)` = 외래키(FK), `?` = NULL 허용

```text
users        (**user_id**, login_id{UK}, password_hash, display_name, created_at)
friendship   (**user_a_id** → users(user_id), **user_b_id** → users(user_id),
              requested_by → users(user_id), status, created_at, accepted_at?)
chat_room    (**room_id**, name, invite_code{UK}, created_by → users(user_id), created_at)
room_member  (**member_id**, room_id → chat_room(room_id), user_id → users(user_id),
              role, kakao_name?, joined_at)
              {UK (room_id, user_id)}, {UK (room_id, kakao_name)}
import_job   (**job_id**, room_id → chat_room(room_id), uploaded_by → users(user_id),
              file_name, file_hash, status, total_lines?, imported_count?, error_message?,
              started_at, finished_at?)
              {UK (job_id, room_id)}, {부분 UK (room_id, file_hash) WHERE status <> 'FAILED'}
chat_message (**message_id**, room_id, job_id, line_no, sent_at, sender_name, content)
              (job_id, room_id) → import_job(job_id, room_id), {UK (job_id, line_no)}
wiki_page    (**page_id**, room_id → chat_room(room_id), title, author_id → users(user_id),
              visibility, version, created_at)
              {UK (room_id, title)}
page_revision(**revision_id**, page_id → wiki_page(page_id), version, content,
              editor_id → users(user_id), edit_summary?, created_at)
              {UK (page_id, version)}
page_source  (**page_id** → wiki_page(page_id), **message_id** → chat_message(message_id),
              added_by → users(user_id), added_at)
```

### 3.2 관계별 카디널리티·선택성 (FK 16개 전부)

읽는 법: "부모 1 : 자식 N"에서 **자식 쪽 선택성**은 "부모 하나에 자식이 없어도 되는가(0..N) / 꼭 하나 이상인가(1..N)", **부모 쪽 선택성**은 FK 컬럼이 NOT NULL이면 "자식은 반드시 부모 1개(1)".

| # | 부모 (1) | 자식 (N) | FK 컬럼 | 부모 쪽 | 자식 쪽 | ON DELETE | 의미 |
|---|---|---|---|---|---|---|---|
| R1 | users | chat_room | created_by | 반드시 1 | 0..N | NO ACTION | 사용자는 방을 안 만들 수도, 여러 개 만들 수도 |
| R2 | chat_room | room_member | room_id | 반드시 1 | **1..N** | CASCADE | 방에는 방장 행이 최소 1개 (FUNC-03 한 트랜잭션, BR-03) |
| R3 | users | room_member | user_id | 반드시 1 | 0..N | CASCADE | R2+R3 = users N : M chat_room (연결 엔터티 room_member) |
| R4 | users | friendship | user_a_id | 반드시 1 | 0..N | CASCADE | R4+R5 = users N : M users (자기 참조, 한 쌍 한 행) |
| R5 | users | friendship | user_b_id | 반드시 1 | 0..N | CASCADE | |
| R6 | users | friendship | requested_by | 반드시 1 | 0..N | CASCADE | CHECK로 a 또는 b 중 하나 |
| R7 | chat_room | import_job | room_id | 반드시 1 | 0..N | CASCADE | 가져오기를 안 한 방도 있음 |
| R8 | users | import_job | uploaded_by | 반드시 1 | 0..N | NO ACTION | |
| R9 | import_job | chat_message | (job_id, room_id) | 반드시 1 | 0..N | CASCADE | FAILED 작업은 메시지 0건, DONE은 imported_count건 |
| R10 | chat_room | wiki_page | room_id | 반드시 1 | 0..N | CASCADE | |
| R11 | users | wiki_page | author_id | 반드시 1 | 0..N | NO ACTION | |
| R12 | wiki_page | page_revision | page_id | 반드시 1 | **1..N** | CASCADE | 문서는 1번 이력과 함께 생김 (FUNC-07 한 트랜잭션) |
| R13 | users | page_revision | editor_id | 반드시 1 | 0..N | NO ACTION | |
| R14 | wiki_page | page_source | page_id | 반드시 1 | 0..N | CASCADE | R14+R15 = wiki_page N : M chat_message (근거 메시지) |
| R15 | chat_message | page_source | message_id | 반드시 1 | 0..N | CASCADE | |
| R16 | users | page_source | added_by | 반드시 1 | 0..N | NO ACTION | |

- 모든 FK 컬럼이 NOT NULL이므로 부모 쪽은 전부 "반드시 1"(필수 참여)이다. NULL 허용 FK는 없다.
- 자식 쪽 최소 1(R2, R12)은 FK만으로는 강제할 수 없어서, 부모와 첫 자식을 **같은 트랜잭션**에서 넣는 것으로 보장한다. `tests/integrity.sh`의 불변식 질의가 "방장 없는 방 0개, 이력 없는 문서 0개"를 확인한다.

## 4. 정규화: 함수 종속과 3NF 근거, 비정규화 (E5)

모든 테이블은 1NF(원자값, 반복 그룹 없음)이다. 아래 표의 결정자(→ 왼쪽)가 모두 후보키이면 BCNF(따라서 3NF)이다.

| 테이블 | 함수 종속 (FD) | 후보키 | 판정 |
|---|---|---|---|
| users | user_id → login_id, password_hash, display_name, created_at · login_id → user_id | {user_id}, {login_id} | BCNF |
| friendship | (user_a_id, user_b_id) → requested_by, status, created_at, accepted_at | {user_a_id, user_b_id} | BCNF. 쌍을 (작은 id, 큰 id)로 정규화해서 (a,b)/(b,a) 두 행이 생기지 않음 |
| chat_room | room_id → name, invite_code, created_by, created_at · invite_code → room_id | {room_id}, {invite_code} | BCNF |
| room_member | member_id → room_id, user_id, role, kakao_name, joined_at · (room_id, user_id) → member_id · (room_id, kakao_name) → member_id | {member_id}, {room_id, user_id} | BCNF. 사람-방 관계 속성(role, kakao_name)을 users나 chat_room에 두지 않고 연결 엔터티에 둠 |
| import_job | job_id → room_id, uploaded_by, file_name, file_hash, status, total_lines, imported_count, error_message, started_at, finished_at | {job_id} ((job_id, room_id) UNIQUE는 복합 FK 대상용 슈퍼키) | BCNF |
| chat_message | message_id → room_id, job_id, line_no, sent_at, sender_name, content · (job_id, line_no) → message_id · **job_id → room_id** | {message_id}, {job_id, line_no} | **3NF 위반(의도적)**: message_id → job_id → room_id 이행 종속. 4.1 참고 |
| wiki_page | page_id → room_id, title, author_id, visibility, version, created_at · (room_id, title) → page_id | {page_id}, {room_id, title} | BCNF (단, version은 이력에서 유도 가능한 값 → 4.2) |
| page_revision | revision_id → page_id, version, content, editor_id, edit_summary, created_at · (page_id, version) → revision_id | {revision_id}, {page_id, version} | BCNF. 본문을 wiki_page에 두지 않고 버전마다 한 행 → 수정 이력이 반복 컬럼 없이 쌓임 |
| page_source | (page_id, message_id) → added_by, added_at | {page_id, message_id} | BCNF. N:M을 연결 테이블로 분해 |

정규화로 나눈 주요 결정: ① 문서 본문을 `page_revision`으로 분리(버전 반복 그룹 제거), ② 사람-방 관계를 `room_member`로 분리(N:M), ③ 근거 메시지를 `page_source`로 분리(N:M), ④ 가져오기 메타데이터(파일명·해시·상태)를 메시지마다 반복하지 않고 `import_job`으로 분리.

### 4.1 비정규화 ①: `chat_message.room_id` (이행 종속 job_id → room_id)

| 항목 | 내용 |
|---|---|
| 이유 | 가장 많이 쓰는 질의(QRY-22 검색, QRY-33 건수, QRY-23·24 통계)가 모두 `WHERE room_id = ? AND sent_at …`이다. room_id가 import_job에만 있으면 매번 JOIN해야 하고, **(room_id, sent_at) 복합 인덱스를 한 테이블에 만들 수 없다**. 실측: 이 인덱스로 +20만 건에서 18.98 ms → 2.21 ms (실습 서버, [verification-report 4장](verification-report.md#4-성능-인덱스-전후-실행-계획-f4)) |
| 위험 | ① 갱신 이상: 메시지의 room_id가 작업의 방과 달라질 수 있음 ② 저장 공간: 행마다 8바이트 |
| 위험 통제 | ① `import_job`에 UNIQUE(job_id, room_id)를 두고 `chat_message`에서 **복합 FK (job_id, room_id) → import_job(job_id, room_id)**로 참조 → 다른 방 번호로는 INSERT 자체가 23503으로 거부됨(`tests/integrity.sh` "메시지의 방이 작업의 방과 다름"). ② 메시지와 작업의 room_id를 바꾸는 UPDATE 경로가 앱에 없음. ③ 방 삭제 시 CASCADE가 import_job → chat_message로 함께 지움 |

### 4.2 비정규화 ②: `wiki_page.version` (= MAX(page_revision.version), 유도 속성)

| 항목 | 내용 |
|---|---|
| 이유 | 낙관적 잠금(QRY-15)은 **한 행에 대한 조건부 UPDATE** `UPDATE wiki_page SET version = version + 1 WHERE page_id = ? AND version = ?`로 해야 원자적이다. 이 UPDATE가 wiki_page 행 잠금을 잡아 동시 저장을 줄 세운다. MAX()를 매번 계산하면 두 세션이 같은 MAX를 읽고 둘 다 통과할 수 있다 |
| 위험 | wiki_page.version과 이력의 최대 버전이 어긋날 수 있음 (UPDATE만 되고 이력 INSERT가 빠지는 경우) |
| 위험 통제 | QRY-15와 QRY-12(새 이력)를 **한 트랜잭션**(FUNC-08)으로 묶어 둘 다 되거나 둘 다 안 됨. `page_revision` UNIQUE(page_id, version)가 같은 버전 이력 중복을 막음. `tests/integrity.sh` 불변식 "wiki_page.version = MAX(page_revision.version)"이 0건 위반인지 매번 확인 |

### 4.3 중복처럼 보이지만 비정규화가 아닌 것

- `chat_room.created_by`와 `room_member.role='OWNER'`: created_by는 "누가 만들었나"(고정된 사실), role은 "지금 권한"이라 의미가 다르다. 방장 위임 기능이 생기면 둘이 달라지는 것이 정상이다. 현재는 FUNC-03이 둘을 한 트랜잭션에서 같은 사용자로 넣는다.
- `chat_message.sender_name`과 `room_member.kakao_name`: 메시지의 보낸 사람은 파일에 적힌 이름 그대로의 사실이고, 앱 사용자와의 연결은 통계(QRY-23)에서 LEFT JOIN으로만 한다(아직 참여하지 않은 사람도 메시지는 남아야 하므로 FK로 묶지 않음).

## 5. 데이터 사전 (E6)

표기: 키 = PK 기본키 / UK 후보키(UNIQUE) / FK→참조 테이블 (CASCADE = ON DELETE CASCADE). NULL = 허용 여부. 아래 표는 실제 DB 카탈로그(`information_schema.columns`, `pg_constraint`)에서 뽑은 값이며 [`db/schema.sql`](../db/schema.sql)과 같다. 자료형은 schema.sql 표기(BIGSERIAL = BIGINT + 시퀀스 기본값). CHECK 수는 카탈로그와 대조해 일치를 확인함.

### 5.1 users — 사용자 계정

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `user_id` | 사용자 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('users_user_id_seq')` |  |
| `login_id` | 로그인 아이디 (영소문자·숫자·_ 4~30자) | VARCHAR(30) | UK | NOT NULL |  | `login_id ~ '^[a-z0-9_]{4,30}$'` |
| `password_hash` | BCrypt 해시 (원문 비밀번호는 저장 안 함) | VARCHAR(100) |  | NOT NULL |  |  |
| `display_name` | 화면에 보이는 이름 | VARCHAR(30) |  | NOT NULL |  | `length(trim(display_name)) > 0` |
| `created_at` | 가입 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

### 5.2 friendship — 친구 관계 (한 쌍 한 행)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `user_a_id` | 두 사람 중 작은 user_id | BIGINT | PK(user_a_id, user_b_id) FK→users CASCADE | NOT NULL |  |  |
| `user_b_id` | 두 사람 중 큰 user_id | BIGINT | PK(user_a_id, user_b_id) FK→users CASCADE | NOT NULL |  |  |
| `requested_by` | 요청을 보낸 사람 (a 또는 b) | BIGINT | FK→users CASCADE | NOT NULL |  |  |
| `status` | PENDING(요청) / ACCEPTED(수락) | VARCHAR(10) |  | NOT NULL | `'PENDING'` | `status IN ('PENDING','ACCEPTED')` |
| `created_at` | 요청 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |
| `accepted_at` | 수락 시각 (ACCEPTED일 때만 값) | TIMESTAMPTZ |  | 허용 |  |  |

- 테이블 CHECK: `user_a_id < user_b_id` · `requested_by IN (user_a_id, user_b_id)` · `(status = 'ACCEPTED') = (accepted_at IS NOT NULL)`
- 추가 인덱스: `idx_friendship_user_b` btree (user_b_id)

### 5.3 chat_room — 단톡방 (= 위키 하나)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `room_id` | 방 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('chat_room_room_id_seq')` |  |
| `name` | 방 이름 | VARCHAR(50) |  | NOT NULL |  | `length(trim(name)) > 0` |
| `invite_code` | 8자리 초대 코드 | CHAR(8) | UK | NOT NULL |  |  |
| `created_by` | 방을 만든 사용자 | BIGINT | FK→users | NOT NULL |  |  |
| `created_at` | 만든 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

### 5.4 room_member — 방 멤버 (users N:M chat_room 연결)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `member_id` | 멤버 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('room_member_member_id_seq')` |  |
| `room_id` | 방 | BIGINT | UK(room_id, kakao_name) UK(room_id, user_id) FK→chat_room CASCADE | NOT NULL |  |  |
| `user_id` | 사용자 | BIGINT | UK(room_id, user_id) FK→users CASCADE | NOT NULL |  |  |
| `role` | OWNER(방장) / MEMBER | VARCHAR(10) |  | NOT NULL | `'MEMBER'` | `role IN ('OWNER','MEMBER')` |
| `kakao_name` | 카톡 닉네임: 내보내기 파일의 보낸 사람과 연결 (방 안에서 유일, NULL은 여러 개 허용) | VARCHAR(30) | UK(room_id, kakao_name) | 허용 |  |  |
| `joined_at` | 참여 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

- 추가 인덱스: `idx_room_member_user` btree (user_id)

### 5.5 import_job — 대화 가져오기 작업

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `job_id` | 작업 번호 (대리키) | BIGSERIAL | PK UK(job_id, room_id) | NOT NULL | `nextval('import_job_job_id_seq')` |  |
| `room_id` | 가져온 방 | BIGINT | UK(job_id, room_id) FK→chat_room CASCADE | NOT NULL |  |  |
| `uploaded_by` | 파일을 올린 사용자 | BIGINT | FK→users | NOT NULL |  |  |
| `file_name` | 올린 파일 이름 | VARCHAR(200) |  | NOT NULL |  |  |
| `file_hash` | 파일 SHA-256 (16진 64자, 중복 업로드 판별) | CHAR(64) |  | NOT NULL |  |  |
| `status` | RUNNING / DONE / FAILED | VARCHAR(10) |  | NOT NULL |  | `status IN ('RUNNING','DONE','FAILED')` |
| `total_lines` | 파일 전체 줄 수 | INT |  | 허용 |  | `total_lines >= 0` |
| `imported_count` | 저장한 메시지 수 (DONE이면 필수) | INT |  | 허용 |  | `imported_count >= 0` |
| `error_message` | 실패 사유 (FAILED이면 필수) | VARCHAR(500) |  | 허용 |  |  |
| `started_at` | 시작 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |
| `finished_at` | 끝난 시각 | TIMESTAMPTZ |  | 허용 |  |  |

- 테이블 CHECK: `status <> 'FAILED' OR error_message IS NOT NULL` · `status <> 'DONE' OR imported_count IS NOT NULL`
- 추가 인덱스: `uq_import_job_room_file` btree (room_id, file_hash) WHERE ((status) <> 'FAILED')

### 5.6 chat_message — 가져온 카톡 메시지 (핵심 이력, 시드 22,000행)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `message_id` | 메시지 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('chat_message_message_id_seq')` |  |
| `room_id` | 방 (job_id로 유도 가능한 반정규화 컬럼, 복합 FK로 일치 강제) | BIGINT | FK→import_job(job_id, room_id) CASCADE | NOT NULL |  |  |
| `job_id` | 가져온 작업 | BIGINT | UK(job_id, line_no) FK→import_job(job_id, room_id) CASCADE | NOT NULL |  |  |
| `line_no` | 파일 안의 줄 번호 | INT | UK(job_id, line_no) | NOT NULL |  | `line_no > 0` |
| `sent_at` | 보낸 시각 (Asia/Seoul로 파싱) | TIMESTAMPTZ |  | NOT NULL |  |  |
| `sender_name` | 보낸 사람 카톡 닉네임 (파일 그대로) | VARCHAR(30) |  | NOT NULL |  |  |
| `content` | 메시지 내용 (여러 줄 가능) | TEXT |  | NOT NULL |  | `length(content) <= 10000` |

- 추가 인덱스: `idx_chat_message_content_trgm` gin (content gin_trgm_ops) · `idx_chat_message_room_sent` btree (room_id, sent_at)

### 5.7 wiki_page — 위키 문서 (본문은 page_revision)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `page_id` | 문서 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('wiki_page_page_id_seq')` |  |
| `room_id` | 문서가 속한 방 | BIGINT | UK(room_id, title) FK→chat_room CASCADE | NOT NULL |  |  |
| `title` | 제목 (방 안에서 유일) | VARCHAR(100) | UK(room_id, title) | NOT NULL |  | `length(trim(title)) > 0` |
| `author_id` | 작성자 | BIGINT | FK→users | NOT NULL |  |  |
| `visibility` | PRIVATE / FRIENDS / ROOM 공개 범위 | VARCHAR(10) |  | NOT NULL | `'ROOM'` | `visibility IN ('PRIVATE','FRIENDS','ROOM')` |
| `version` | 현재 버전 번호 (낙관적 잠금 기준값) | INT |  | NOT NULL | `1` | `version >= 1` |
| `created_at` | 처음 만든 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

- 추가 인덱스: `idx_wiki_page_room` btree (room_id)

### 5.8 page_revision — 문서 수정 이력 (버전마다 한 행)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `revision_id` | 이력 번호 (대리키) | BIGSERIAL | PK | NOT NULL | `nextval('page_revision_revision_id_seq')` |  |
| `page_id` | 문서 | BIGINT | UK(page_id, version) FK→wiki_page CASCADE | NOT NULL |  |  |
| `version` | 이 이력의 버전 번호 | INT | UK(page_id, version) | NOT NULL |  | `version >= 1` |
| `content` | 그 버전의 본문 전체 | TEXT |  | NOT NULL |  | `length(content) <= 50000` |
| `editor_id` | 고친 사람 | BIGINT | FK→users | NOT NULL |  |  |
| `edit_summary` | 수정 요약 | VARCHAR(200) |  | 허용 |  |  |
| `created_at` | 저장 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

### 5.9 page_source — 문서의 근거 메시지 (wiki_page N:M chat_message)

| 컬럼 | 의미 | 자료형 | 키 | NULL | 기본값 | CHECK |
|---|---|---|---|:-:|---|---|
| `page_id` | 문서 | BIGINT | PK(page_id, message_id) FK→wiki_page CASCADE | NOT NULL |  |  |
| `message_id` | 근거 메시지 | BIGINT | PK(page_id, message_id) FK→chat_message CASCADE | NOT NULL |  |  |
| `added_by` | 연결한 사용자 | BIGINT | FK→users | NOT NULL |  |  |
| `added_at` | 연결 시각 | TIMESTAMPTZ |  | NOT NULL | `now()` |  |

- 추가 인덱스: `idx_page_source_message` btree (message_id)

## 6. 대표 SQL 분류: JOIN·집계·서브쿼리/CTE (E9)

질의는 33개(QRY-01 ~ QRY-33), 모두 손으로 쓴 SQL을 `NamedParameterJdbcTemplate`의 이름 있는 파라미터(`:name` → PreparedStatement `?`)로 실행한다. 원문 전체는 spec.xlsx Query 시트에 있다. 요구 기준: **JOIN 3개 / 집계 2개 / 서브쿼리 또는 CTE 1개 이상** → 아래처럼 JOIN 9개, 집계 4개, 서브쿼리·CTE 4개.

| QRY | 이름 | JOIN | 집계 | 서브쿼리·CTE | 소스 |
|---|---|:-:|:-:|:-:|---|
| QRY-13 | 근거 메시지 연결 (INSERT … SELECT) | | | ✓ INSERT … SELECT | [WikiRepository.java:64-74](../src/main/java/com/talkwiki/wiki/WikiRepository.java#L64-L74) |
| QRY-14 | 문서 조회 + 권한 검사 | ✓ JOIN 3 (room_member, page_revision, users) | | ✓ 상관 EXISTS (friendship) | [WikiRepository.java:76-99](../src/main/java/com/talkwiki/wiki/WikiRepository.java#L76-L99) |
| QRY-16 | 수정 이력 목록 | ✓ page_revision ⋈ users | | | [WikiRepository.java:112-124](../src/main/java/com/talkwiki/wiki/WikiRepository.java#L112-L124) |
| QRY-17 | 볼 수 있는 문서 목록 | ✓ JOIN 2 | | ✓ **CTE** `WITH visible` + EXISTS | [WikiRepository.java:126-152](../src/main/java/com/talkwiki/wiki/WikiRepository.java#L126-L152) |
| QRY-23 | 보낸 사람별 메시지 수 | ✓ LEFT JOIN 2 (room_member, users) | ✓ COUNT·MIN·MAX + GROUP BY | | [StatsService.java:53-66](../src/main/java/com/talkwiki/stats/StatsService.java#L53-L66) |
| QRY-24 | 월별 메시지 수 | | ✓ COUNT + GROUP BY date_trunc | | [StatsService.java:67-75](../src/main/java/com/talkwiki/stats/StatsService.java#L67-L75) |
| QRY-25 | 내 방 목록 + 멤버 수 | ✓ room_member ⋈ chat_room | ✓ COUNT | ✓ 스칼라 서브쿼리 | [RoomRepository.java:85-98](../src/main/java/com/talkwiki/room/RoomRepository.java#L85-L98) |
| QRY-27 | 근거 메시지 보여 주기 | ✓ page_source ⋈ chat_message | | | [WikiRepository.java:165-175](../src/main/java/com/talkwiki/wiki/WikiRepository.java#L165-L175) |
| QRY-30 | 내 친구·요청 목록 | ✓ friendship ⋈ users (CASE 조인 조건) | | | [FriendService.java:62-75](../src/main/java/com/talkwiki/friend/FriendService.java#L62-L75) |
| QRY-31 | 이미 가져온 작업 찾기 | ✓ import_job ⋈ users | | | [ImportRepository.java:83-93](../src/main/java/com/talkwiki/imports/ImportRepository.java#L83-L93) |
| QRY-32 | 최근 가져오기 기록 | ✓ import_job ⋈ users | | | [ImportRepository.java:95-106](../src/main/java/com/talkwiki/imports/ImportRepository.java#L95-L106) |
| QRY-33 | 검색 결과 전체 건수 (페이지 수) | | ✓ count(*) | | [SearchService.java:106-114](../src/main/java/com/talkwiki/search/SearchService.java#L106-L114) |
| **합계** | | **9** | **4** | **4** | 기준 3 / 2 / 1 충족 |

그 밖의 대표 SQL(분류 외): QRY-15 조건부 UPDATE(낙관적 잠금), QRY-19 `INSERT … ON CONFLICT DO NOTHING`, QRY-22 복합 조건 검색 + 정렬 + LIMIT/OFFSET, QRY-07~09 가져오기 트랜잭션.

## 7. 주요 기능의 실제 SQL과 트랜잭션 경계 (E20)

ORM은 쓰지 않는다. 트랜잭션은 Spring `@Transactional`(또는 `TransactionTemplate`)이 메서드 진입 시 커넥션의 `autoCommit=false`(= BEGIN), 정상 반환 시 COMMIT, 런타임 예외 시 ROLLBACK을 보낸다. 격리 수준을 적지 않은 곳은 PostgreSQL 기본값 **READ COMMITTED**. `@Transactional`이 없는 단일 문은 자동 커밋(문 하나 = 트랜잭션 하나).

### 7.1 기능별 트랜잭션 경계

| 기능 (FUNC) | BEGIN 위치 | 트랜잭션 안의 SQL (순서) | COMMIT / ROLLBACK | 격리 수준·잠금 | 재시도 |
|---|---|---|---|---|---|
| 회원가입 FUNC-01 | 없음 (자동 커밋) | QRY-01 INSERT users | 문 단위 자동 커밋. 23505 → "이미 쓰는 아이디" | RC | – |
| 방 만들기 FUNC-03 | `tx.execute(...)` 진입 [RoomService.java:36](../src/main/java/com/talkwiki/room/RoomService.java#L36) | QRY-03 INSERT chat_room → QRY-04 INSERT room_member(OWNER) | 람다 반환 시 COMMIT, 예외 시 ROLLBACK (방만 생기는 일 없음) | RC | 초대 코드 23505면 새 코드로 트랜잭션 전체 최대 3회 |
| 방 참여 FUNC-04 | 없음 | QRY-05 SELECT → QRY-06 INSERT room_member | 문 단위. 동시 두 번 눌러도 UNIQUE가 하나만 허용(23505) | RC | – |
| 대화 가져오기 FUNC-05 | `doImport` @Transactional [ImportService.java:101-103](../src/main/java/com/talkwiki/imports/ImportService.java#L101-L103) | `SET LOCAL lock_timeout='5s'` → QRY-21 → QRY-07 INSERT import_job(RUNNING) → QRY-08 INSERT chat_message × n (1,000건 batch) → QRY-09 UPDATE import_job(DONE) | 반환 시 COMMIT. 형식 오류·연결 끊김·23505 → 전체 ROLLBACK, 이어서 **REQUIRES_NEW** 새 트랜잭션으로 QRY-10 INSERT(FAILED) 후 COMMIT ([ImportService.java:128-135](../src/main/java/com/talkwiki/imports/ImportService.java#L128-L135)) | RC. 같은 파일 동시 업로드는 부분 UNIQUE 인덱스 행에서 대기 → 앞 트랜잭션 COMMIT 시 23505, 5초 넘으면 55P03 | `TxRetry`: 40P01·40001이면 트랜잭션 전체 최대 3회 ([RoomController.java:122](../src/main/java/com/talkwiki/room/RoomController.java#L122)) |
| 문서 작성 FUNC-07 | `createPage` @Transactional [WikiService.java:30-31](../src/main/java/com/talkwiki/wiki/WikiService.java#L30-L31) | QRY-21 → QRY-11 INSERT wiki_page → QRY-12 INSERT page_revision(v1) → QRY-13 INSERT page_source … SELECT | 반환 시 COMMIT. 연결 수 ≠ 요청 수(다른 방 메시지) → 예외 → 전체 ROLLBACK (TEST-09) | RC. 잠금 순서 wiki_page → page_revision → page_source 고정 | TxRetry ([WikiController.java:67](../src/main/java/com/talkwiki/wiki/WikiController.java#L67)) |
| 문서 수정 FUNC-08 | `updatePage` @Transactional [WikiService.java:67-68](../src/main/java/com/talkwiki/wiki/WikiService.java#L67-L68) | QRY-14 권한 확인 → **QRY-15 UPDATE wiki_page … WHERE version = :expected** (행 잠금 획득) → QRY-12 INSERT page_revision | 반환 시 COMMIT(행 잠금 해제). QRY-15가 0행이면 `setRollbackOnly()` → ROLLBACK, 409 | RC + 조건부 UPDATE(낙관적 잠금). 두 번째 세션은 행 잠금 대기 후 version이 바뀐 행을 재평가해 0행 | TxRetry ([WikiController.java:116](../src/main/java/com/talkwiki/wiki/WikiController.java#L116)) |
| 문서 조회·목록·이력 FUNC-09~11 | @Transactional(readOnly) | QRY-14 / QRY-16 / QRY-21 → QRY-17 | 읽기 전용 COMMIT | RC | – |
| 공개 범위 변경 FUNC-12 | 없음 | QRY-18 UPDATE … AND author_id = :userId | 문 단위. 0행 → 403 | RC | – |
| 친구 요청·수락 FUNC-13·14 | 없음 | QRY-19 INSERT … ON CONFLICT DO NOTHING / QRY-20 UPDATE … AND status='PENDING' | 문 단위. 동시 맞요청은 ON CONFLICT가 흡수 | RC | – |
| 메시지 검색 FUNC-15 | `searchMessages` @Transactional(readOnly, **REPEATABLE READ**) [SearchService.java:90-91](../src/main/java/com/talkwiki/search/SearchService.java#L90-L91) | QRY-21 → QRY-33 count(*) → QRY-22 정렬 + LIMIT/OFFSET | 읽기 전용 COMMIT | RR: 건수와 페이지가 같은 스냅샷 (그사이 가져오기가 커밋돼도 "결과 N건"과 목록이 어긋나지 않음) | – |
| 방 통계 FUNC-16 | `roomStats` @Transactional(readOnly, **REPEATABLE READ**) [StatsService.java:49-50](../src/main/java/com/talkwiki/stats/StatsService.java#L49-L50) | QRY-21 → QRY-23 → QRY-24 | 읽기 전용 COMMIT | RR: 두 집계의 합계가 항상 같음 (TEST-10) | – |

### 7.2 핵심 트랜잭션의 실제 SQL

**대화 가져오기 (FUNC-05)** — 전부 아니면 전무

```sql
BEGIN;                                   -- doImport() 진입 (READ COMMITTED)
SET LOCAL lock_timeout = '5s';
SELECT member_id, role, kakao_name FROM room_member WHERE room_id = $1 AND user_id = $2;          -- QRY-21
INSERT INTO import_job (room_id, uploaded_by, file_name, file_hash, status)
VALUES ($1, $2, $3, $4, 'RUNNING') RETURNING job_id;                                              -- QRY-07
INSERT INTO chat_message (room_id, job_id, line_no, sent_at, sender_name, content)
VALUES ($1, $2, $3, $4, $5, $6);         -- QRY-08, 같은 PreparedStatement로 1,000건씩 batch
UPDATE import_job SET status = 'DONE', total_lines = $1, imported_count = $2, finished_at = now()
WHERE job_id = $3 AND status = 'RUNNING';                                                         -- QRY-09
COMMIT;                                  -- 정상 반환. 형식 오류/연결 끊김이면 ROLLBACK 후 ↓
BEGIN; INSERT INTO import_job (..., status, error_message, finished_at) VALUES (..., 'FAILED', $5, now()); COMMIT;  -- QRY-10 (REQUIRES_NEW)
```

**문서 수정 (FUNC-08)** — 낙관적 잠금

```sql
BEGIN;                                   -- updatePage() 진입
SELECT … FROM wiki_page p JOIN room_member rm … JOIN page_revision r … JOIN users u …
WHERE p.page_id = $1 AND (권한 조건 + EXISTS friendship);                                         -- QRY-14
UPDATE wiki_page SET version = version + 1 WHERE page_id = $1 AND version = $2;                  -- QRY-15 (1행이면 계속, 0행이면 ROLLBACK → 409)
INSERT INTO page_revision (page_id, version, content, editor_id, edit_summary) VALUES ($1, $2, $3, $4, $5);  -- QRY-12
COMMIT;
```

**메시지 검색 (FUNC-15)** — 복합 조건 + 정렬 + 페이지

```sql
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT count(*) FROM chat_message
WHERE room_id = $1 AND sent_at >= $2 AND sent_at < $3 AND content ILIKE '%' || $4 || '%';        -- QRY-33
SELECT message_id, sent_at, sender_name, content FROM chat_message
WHERE room_id = $1 AND sent_at >= $2 AND sent_at < $3 AND content ILIKE '%' || $4 || '%'
ORDER BY sent_at DESC, message_id DESC   -- 정렬은 enum 화이트리스트(최신순/오래된순/보낸 사람순)의 고정 문자열
LIMIT $5 OFFSET $6;                                                                               -- QRY-22 (한 페이지 20건)
COMMIT;
```

**방 통계 (FUNC-16)** — 같은 스냅샷의 두 집계

```sql
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT m.sender_name, u.display_name, COUNT(*), MIN(m.sent_at), MAX(m.sent_at)
FROM chat_message m LEFT JOIN room_member rm ON rm.room_id = m.room_id AND rm.kakao_name = m.sender_name
LEFT JOIN users u ON u.user_id = rm.user_id
WHERE m.room_id = $1 GROUP BY m.sender_name, u.display_name ORDER BY 3 DESC;                     -- QRY-23
SELECT date_trunc('month', sent_at), COUNT(*) FROM chat_message WHERE room_id = $1
GROUP BY 1 ORDER BY 1;                                                                            -- QRY-24
COMMIT;
```

교착 상태 대비(E15): 여러 테이블을 바꾸는 트랜잭션은 항상 같은 순서(wiki_page → page_revision → page_source, import_job → chat_message)로 잠근다. 그래도 40P01(교착)·40001(직렬화 실패)이 나면 `TxRetry`가 트랜잭션 **전체**를 100·200·400 ms 간격으로 최대 3회 다시 실행한다([TxRetry.java](../src/main/java/com/talkwiki/common/TxRetry.java), TEST-11).
