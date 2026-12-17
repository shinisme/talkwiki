# 사용자 시나리오 — TalkWiki (단톡방마다 생기는 작은 위키)

| 항목 | 내용 |
|---|---|
| 팀명 | TalkWiki |
| 팀원 (이름/학번) | 신승연 / 2024112182 |
| 제출일 | 2026-12-19 (최종 제출 마감 12/19(토) 저녁, 12/14 공지로 변경 · v1: 2026-11-30) |
| 문서 버전 | v3 |
| 실행 주소 | http://203.252.136.17:60418 (실습 서버) · 소스 https://github.com/shinisme/talkwiki |

> **v2 변경 내역**: 구현을 끝내고 실습 서버에서 실제로 실행한 화면과 결과로 각 시나리오의 실행 예시를 바꿨다(가져온 건수, 오류 문구, 상태 코드). 각 시나리오 끝에 **실제 화면**을 붙였고, 4.5에 실습 서버 실행 절차를, 7장에 테스트 결과 요약을 추가했다. 테이블·요구사항 ID는 v1과 같다.
>
> **v2 보완 (2026-12-17, 12/14·12/16 공지 반영)**: 서버 안 DB 접속을 `127.0.0.1:5433`으로 변경, 연결 풀 최대 5개, 초기 DB 비밀번호 변경(깃에는 없음), 자동 재시작 cron, 교착 상태 검증 TEST-11 추가(4.3, 7장), 검증 보고서 `docs/verification-report.md`.
>
> **v3 변경 내역 (2026-12-17, 안내 PPT 공통 요구사항 점검)**: 메시지 검색에 **정렬(최신순/오래된순/보낸 사람순)과 페이지 이동(20건씩, LIMIT/OFFSET)** 추가(SC-01, 4.4, TEST-12). 설계 근거 문서 [`TalkWiki_design.md`](TalkWiki_design.md) 추가 — 문제 정의, 역할·업무 규칙 12개, 관계 스키마, 함수 종속·3NF·비정규화, 데이터 사전, 대표 SQL 분류, 트랜잭션 경계. ERD v3(카디널리티·선택성 표기). 인덱스 측정값을 새 QRY-22로 다시 잼(4.4, 7장).

## 1. 프로젝트 개요

단톡방에서는 "회비 얼마였지?", "그 과제 링크 어디 있어?" 같은 질문이 매번 반복된다. 카톡 공지는 하나만 걸 수 있고, 중요한 정보는 메시지 수천 개 사이에 묻힌다.
TalkWiki는 **단톡방 하나 = 위키 하나**로 묶는 웹 서비스다. 카카오톡의 "대화 내보내기" txt 파일을 가져와 메시지를 DB에 저장하고, 방 멤버가 그 메시지를 근거로 위키 문서를 만들고 함께 고친다.
관리하는 데이터는 사용자·친구 관계·방·방 멤버·가져온 메시지·위키 문서·수정 이력이다. 문서마다 **나만 / 친구 / 방 전체** 공개 범위를 둔다.

**왜 DB가 필요한가**: (1) 여러 멤버가 같은 문서를 동시에 고치므로 갱신 손실을 막아야 하고, (2) 수천~수만 줄 대화 가져오기는 중간에 실패하면 전부 취소돼야 하며, (3) "누가 어떤 문서를 볼 수 있는가"를 친구·멤버 관계로 매번 검사해야 하고, (4) 방·기간·키워드 검색을 인덱스로 빠르게 해야 한다. 파일이나 텍스트로는 이 네 가지를 동시에 보장하기 어렵다.

## 2. 사용자

| 사용자 | 설명 | 데이터 접근 범위 |
|---|---|---|
| 비회원 | 가입·로그인 전 사용자 | `users` 추가(가입)만 가능 |
| 방 멤버 | 초대 코드로 방에 참여한 사용자 (`room_member.role = 'MEMBER'`) | 자기 방의 `chat_message` 조회·가져오기, 볼 수 있는 `wiki_page` 조회·작성·수정, 통계 조회 |
| 방장 | 방을 만든 사용자 (`role = 'OWNER'`) | 방 멤버 권한 + 초대 코드 공유 |
| 문서 작성자 | 해당 `wiki_page.author_id`인 사용자 | 자기 문서의 공개 범위 변경, PRIVATE 문서 단독 열람·수정 |

> 공개 범위 규칙: PRIVATE = 작성자만, FRIENDS = 작성자 + 작성자와 친구(ACCEPTED)인 방 멤버, ROOM = 방 멤버 전체. 방 멤버가 아니면 어떤 문서도 볼 수 없다.
>
> 역할별 권한 검사 위치와 업무 규칙 BR-01~BR-12(강제하는 제약조건·코드 위치)는 [`TalkWiki_design.md` 2장](TalkWiki_design.md#2-사용자-역할핵심-시나리오업무-규칙-e3).

## 3. 시나리오

등장인물(모두 가짜 데이터): 승연(`seungyeon`), 민지(`minji`), 도윤(`doyoon`), 하준(`hajun`), 서아(`seoa`). 방 1 "정통 24학번 동기방"에는 승연·민지·도윤·하준이 있고, 카톡 닉네임은 각각 신승연·김민지·이도윤·박하준이다.

### SC-01. 단톡방 대화를 가져와 '시험 범위' 위키 문서 만들기 (정상 흐름)

- **사용자**: 승연 (방 1 방장)
- **상황**: 11월 마지막 주, 동기방에서 "시험 범위 어디까지야?" 질문이 또 올라왔다. 답은 지난주 대화 어딘가에 있다.
- **목표**: 최근 대화를 TalkWiki에 가져오고, 시험 범위 메시지를 찾아 방 전체 공개 위키 문서로 남긴다.

**진행 흐름**

1. 승연이 로그인한다. → `users`에서 아이디로 해시를 조회해 BCrypt로 비교 (QRY-02)
2. 카톡 PC에서 내보낸 `KakaoTalk_정통24_1130.txt`(1,250줄)를 방 1에 업로드한다.
3. 앱이 파일 SHA-256을 계산하고 모든 줄을 파싱한 뒤 **하나의 트랜잭션**으로 저장한다.
   멤버 확인(QRY-21) → `import_job`에 RUNNING 행 추가(QRY-07) → `chat_message`에 1,000건씩 batch INSERT(QRY-08) → `import_job`을 DONE으로 변경(QRY-09) → COMMIT
4. 승연이 검색창에 기간 11/20~11/30, 키워드 "시험 범위"를 입력한다. → `chat_message`를 방·기간·키워드로 검색 (QRY-22, 인덱스 `idx_chat_message_room_sent` 사용)
5. 결과 중 메시지 2개를 체크하고 제목 "기말 시험 범위", 공개 범위 "방 전체"로 문서를 만든다.
   한 트랜잭션: 멤버 확인(QRY-21) → `wiki_page` 추가(QRY-11) → `page_revision` 1번 추가(QRY-12) → `page_source`에 근거 메시지 연결(QRY-13)
6. 방 멤버 누구나 문서 목록(QRY-17)에서 새 문서를 본다. 방 통계 화면(QRY-23, QRY-24)에서 메시지 수가 늘어난 것도 확인한다.

**실행 예시**

```bash
# 브라우저에서 하는 동작을 HTTP 요청으로 적음 (Spring Boot + Thymeleaf 폼)
POST /login                     loginId=seungyeon&password=password1
→ 302 /rooms                    "승연님, 환영합니다"

POST /rooms/1/imports           file=KakaoTalk_정통24_1130.txt (1,250줄)
→ 302 /rooms/1                  "메시지 1,213건을 가져왔습니다."   (1,250줄 중 메시지는 1,213개, 나머지 37줄은 머리말·날짜 구분선·여러 줄 메시지의 이어지는 줄)

GET  /rooms/1/messages?from=2026-11-20&to=2026-11-30&q=시험 범위&sort=NEWEST&page=1
→ 200  "결과 13건 중 1–13 · 최신순 · 1 / 1쪽"  [26.11.30 23:35] 시험 범위 12주차까지래 (a) ...
     (v3: 정렬 = 최신순/오래된순/보낸 사람순, 20건씩 페이지 이동. 예: 4월 전체 2,273건 → 114쪽)

POST /rooms/1/pages             title=기말 시험 범위&visibility=ROOM&sourceMessageIds=23176,23079
→ 302 /pages/4                  "문서를 만들었습니다. (버전 1)"

$ psql -d talkwiki -c "SELECT status, imported_count FROM import_job ORDER BY job_id DESC LIMIT 1;"
 status | imported_count
--------+----------------
 DONE   |           1213
```

**결과**: `import_job` 1행(DONE), `chat_message` 1,213행, `wiki_page` 1행(version 1, ROOM), `page_revision` 1행, `page_source` 2행이 추가된다.

**실제 화면 (v2, 실습 서버)**

| 가져오기 성공 | 기간·키워드 검색 → 근거 메시지 고르기 |
|---|---|
| ![가져오기 성공](images/02_import_ok.png) | ![검색](images/03_search.png) |

| 문서 생성 | 방 멤버가 아닌 서아 → 403 |
|---|---|
| ![문서 생성](images/05_page_created.png) | ![403](images/07_seoa_403.png) |

### SC-02. 두 사람이 같은 문서를 동시에 수정 (예외 상황: 동시 갱신)

- **사용자**: 민지, 도윤 (방 1 멤버)
- **상황**: '회비 안내' 문서(현재 version 2, 월 12,000원)를 두 사람이 거의 동시에 열었다. 민지는 금액을 15,000원으로, 도윤은 계좌번호를 고친다. 둘 다 version 2를 보고 수정을 시작했다.
- **기대 동작**: 먼저 저장한 민지의 수정만 반영된다. 도윤은 "다른 사람이 먼저 수정했습니다" 오류와 함께 최신 내용을 받고, 다시 고쳐서 저장한다. 어느 쪽 내용도 조용히 사라지지 않는다.

**진행 흐름**

1. 민지, 도윤이 각자 문서를 연다. → 권한 검사 + 현재 본문 조회 (QRY-14). 화면에 `version = 2`가 숨은 값으로 들어간다.
2. 민지가 먼저 저장한다. 트랜잭션 안에서 `UPDATE wiki_page SET version = version + 1 WHERE page_id = 1 AND version = 2` (QRY-15) → 1행 변경, 이 행에 잠금이 걸린다. → `page_revision`에 version 3 추가(QRY-12) → COMMIT
3. 도윤의 저장 요청도 같은 QRY-15를 실행한다. 민지 트랜잭션이 끝날 때까지 행 잠금에서 기다린 뒤, PostgreSQL이 바뀐 행(version 3)으로 WHERE 조건을 다시 검사한다 → `version = 2`가 아니므로 **0행 변경**.
4. 앱은 0행이면 ROLLBACK하고 `VersionConflictException`을 던진다. 화면에 최신 내용(version 3)과 도윤이 쓴 내용을 나란히 보여 준다.
5. 도윤이 최신 내용에 계좌번호를 다시 고쳐 저장한다 → version 4.

**실행 예시**

```bash
# 터미널 두 개로 재현 (TEST-01)
# 세션 A (민지)                                         # 세션 B (도윤)
talkwiki=# BEGIN;
talkwiki=# UPDATE wiki_page SET version = version + 1
           WHERE page_id = 1 AND version = 2;
UPDATE 1
                                                         talkwiki=# BEGIN;
                                                         talkwiki=# UPDATE wiki_page SET version = version + 1
                                                                    WHERE page_id = 1 AND version = 2;
                                                         -- (A가 끝날 때까지 대기)
talkwiki=# INSERT INTO page_revision ... version 3 ...;
talkwiki=# COMMIT;
                                                         UPDATE 0      ← 충돌 감지
                                                         talkwiki=# ROLLBACK;

# 앱 화면 (도윤)
POST /pages/1/edit   expectedVersion=2&content=...
→ 409  "민지님이 먼저 수정했습니다 (버전 3). 최신 내용을 확인하고 다시 저장해 주세요."
       최신 내용(버전 3·민지)과 내가 쓴 내용(저장 안 됨)을 나란히 보여 주고, 입력칸에 내 글을 그대로 남김
POST /pages/1/edit   expectedVersion=3&content=(합친 내용)
→ 302  "저장했습니다. (버전 4)"
```

**결과**: `wiki_page.version = 3`, `page_revision`에는 version 3이 **1건만** 추가된다. 도윤의 첫 시도는 아무 행도 남기지 않는다. 도윤이 다시 저장하면 version 4가 추가되어 이력에 두 사람의 수정이 모두 남는다.

**실제 화면 (v2, 실습 서버)**

| 도윤의 충돌 화면 (409) | 이력: v1~v4 모두 남음 |
|---|---|
| ![충돌](images/12_doyoon_conflict.png) | ![이력](images/14_revisions.png) |

### SC-03. 대화 가져오기 도중 잘못된 줄·중단·중복 업로드 (예외 상황: 잘못된 입력, 실행 중 중단)

- **사용자**: 하준 (방 1 멤버), 승연
- **상황**:
  (a) 하준이 직접 손으로 편집한 내보내기 파일을 올렸는데 1,503번째 줄이 `[김민지] [오후 25:61] ...`처럼 시간이 깨져 있다.
  (b) 5만 줄짜리 파일을 가져오는 도중 서버가 재시작되어 DB 연결이 끊긴다.
  (c) 승연과 하준이 같은 파일을 거의 동시에 올린다.
- **기대 동작**: (a)(b) 이미 INSERT한 앞부분까지 모두 ROLLBACK되어 메시지가 하나도 남지 않는다. (a)는 실패 이유를 줄 번호와 함께 `import_job`에 FAILED로 기록한다. (c) 한 번만 가져오고 나머지는 "이미 가져온 파일" 오류를 받는다.

**진행 흐름**

1. (a) 앱이 트랜잭션을 시작하고 QRY-21, QRY-07(RUNNING)을 실행한 뒤 메시지를 batch로 넣기 시작한다(QRY-08).
2. (a) 1,503번째 줄에서 시간 파싱이 실패한다 → 예외 → Spring이 **트랜잭션 전체를 ROLLBACK** → 앞의 1,502줄과 RUNNING 작업 행이 모두 사라진다.
3. (a) 앱이 **새 트랜잭션**(`REQUIRES_NEW`)으로 실패 기록을 남긴다 (QRY-10, status = FAILED, error_message = "1503번째 줄 시간 형식 오류: 오후 25:61").
4. (b) 연결이 끊기면 PostgreSQL이 끝나지 않은 트랜잭션을 자동으로 ROLLBACK한다. COMMIT 전이므로 메시지·작업 행이 남지 않는다. 사용자는 같은 파일을 다시 올리면 된다.
5. (c) 승연의 트랜잭션이 QRY-07로 `(room_id=1, file_hash=X)` 행을 넣는다. 하준의 트랜잭션도 같은 키로 QRY-07을 실행하면 부분 UNIQUE 인덱스 `uq_import_job_room_file`에서 **승연 트랜잭션이 끝날 때까지 대기**한다.
   - 승연이 COMMIT하면 → 하준은 UNIQUE 위반(23505) → "이미 가져온 파일입니다".
   - 승연이 ROLLBACK하면 → 하준이 그대로 진행.
   - 5초(`lock_timeout`) 넘게 기다리면 → "다른 사람이 같은 파일을 가져오는 중입니다" (55P03).

**실행 예시**

```bash
POST /rooms/1/imports   file=broken_1503.txt (3,000줄)
→ 방 화면에 오류  "1503번째 줄 시간 형식 오류: 오후 25:61. 아무 메시지도 저장하지 않았습니다."

$ psql -d talkwiki -c "SELECT count(*) FROM chat_message WHERE room_id = 1;"
 count
-------
 21213        ← 업로드 전과 같음

$ psql -d talkwiki -c "SELECT status, error_message FROM import_job ORDER BY job_id DESC LIMIT 1;"
 status |                 error_message
--------+-----------------------------------------------
 FAILED | 1503번째 줄 시간 형식 오류: 오후 25:61

# (c) 같은 파일을 이미 가져온 뒤 다시 업로드
POST /rooms/1/imports   file=KakaoTalk_정통24_1130.txt
→ 방 화면에 오류  "이미 가져온 파일입니다 (12/16 23:36, 승연)."

# (b) 5만 줄 가져오기 도중 psql에서 SELECT pg_terminate_backend(<가져오기 중인 pid>)
POST /rooms/1/imports   file=big_50000.txt
→ "가져오는 도중 DB 연결이 끊겨 작업을 취소했습니다. 커밋 전이라 아무 메시지도 저장되지 않았습니다. 같은 파일을 다시 올려 주세요."
$ psql -c "SELECT count(*) FROM chat_message;"   → 23213 (끊기 전과 같음), RUNNING 작업 0건
# 같은 파일 다시 올리기 → "메시지 49,060건을 가져왔습니다."
```

**결과**: 실패한 가져오기는 `chat_message`에 0행을 남기고, `import_job`에는 FAILED 1행만 남는다(반쯤 들어간 데이터 없음). 같은 파일은 성공 기록(DONE)이 방마다 하나뿐이다.

**실제 화면 (v2, 실습 서버)**

| (a) 1503번째 줄 오류 → 전체 롤백 | (c) 같은 파일 다시 올리기 |
|---|---|
| ![깨진 파일](images/15_broken.png) | ![중복](images/16_dup.png) |

| (b) 가져오기 도중 연결 끊기 → 전체 롤백 | (b) 같은 파일 다시 올리면 정상 |
|---|---|
| ![중단](images/20_abort.png) | ![재업로드](images/21_reupload.png) |

### SC-04. 친구 공개 문서를 친구가 아닌 멤버가 열어 보기 (권한)

- **사용자**: 민지(작성자), 승연(민지의 친구), 하준(방 멤버, 민지에게 친구 요청만 보낸 상태), 서아(방 1 멤버 아님)
- **상황**: 민지가 'MT 준비물' 문서를 FRIENDS로 만들었다. 하준이 단톡방에서 링크 `/pages/2`를 보고 눌렀다.
- **목표**: 친구인 승연만 열 수 있고, 하준과 서아는 문서가 있다는 사실도 알 수 없어야 한다.

**진행 흐름**

1. 승연이 `/pages/2`를 연다 → QRY-14가 방 멤버 JOIN + `friendship`(1,2 ACCEPTED) EXISTS 검사를 통과 → 문서 표시.
2. 하준이 같은 주소를 연다 → 방 멤버지만 민지와의 `friendship.status = 'PENDING'` → QRY-14가 0행 → "문서를 찾을 수 없습니다"(404). 문서 목록(QRY-17)에도 안 보인다.
3. 서아가 연다 → `room_member` JOIN에서 걸러져 0행 → 404.
4. 민지가 하준의 친구 요청을 수락한다 (QRY-20) → 하준이 다시 열면 문서가 보인다.
5. 민지가 공개 범위를 ROOM으로 바꾸면(QRY-18) 방 멤버 모두 볼 수 있다. 민지가 아닌 사람이 바꾸려 하면 0행 → 403.

**실행 예시**

```bash
GET /pages/2   (로그인: seungyeon)  → 200  "MT 준비물 — 수건, 세면도구, 보드게임"
GET /pages/2   (로그인: hajun)      → 404  "문서를 찾을 수 없습니다."
GET /pages/2   (로그인: seoa)       → 404  "문서를 찾을 수 없습니다."
POST /friends/4/accept (로그인: minji) → 302 "하준님과 친구가 되었습니다."
GET /pages/2   (로그인: hajun)      → 200
```

**결과**: `friendship(2,4)`가 PENDING → ACCEPTED로 바뀐 것 외에 데이터 변화 없음. 권한 검사는 앱 코드의 if문이 아니라 **SQL 한 번(QRY-14)** 안에서 이루어진다.

**실제 화면 (v2, 실습 서버)**: 하준이 `/pages/2`를 열면 404 — 문서가 있다는 사실도 드러나지 않는다.

![404](images/08_hajun_404.png)

### 3.1 유스케이스 다이어그램

```mermaid
flowchart LR
    guest["👤 비회원"]
    member["👤 방 멤버"]
    owner["👤 방장"]
    author["👤 문서 작성자"]

    subgraph TalkWiki
        UC1([회원가입·로그인])
        UC2([단톡방 만들기])
        UC3([초대 코드로 참여])
        UC4([카톡 대화 가져오기])
        UC5([메시지 검색])
        UC6([위키 문서 작성])
        UC7([위키 문서 수정])
        UC8([수정 이력 보기])
        UC9([문서 보기])
        UC10([공개 범위 변경])
        UC11([친구 요청·수락])
        UC12([방 통계 보기])
    end

    guest --- UC1
    member --- UC3
    member --- UC4
    member --- UC5
    member --- UC6
    member --- UC7
    member --- UC8
    member --- UC9
    member --- UC11
    member --- UC12
    owner --- UC2
    author --- UC10

    owner -. 방장도 방 멤버 .-> member
    author -. 작성자도 방 멤버 .-> member
    UC6 -. include: 근거 메시지 선택 .-> UC5
    UC7 -. include: 권한 검사 .-> UC9
```

### 3.2 시퀀스 다이어그램 1 — SC-02 동시 수정 (낙관적 잠금)

```mermaid
sequenceDiagram
    autonumber
    actor M as 민지 (브라우저)
    actor D as 도윤 (브라우저)
    participant A as TalkWiki 앱<br/>(WikiService)
    participant DB as PostgreSQL

    M->>A: GET /pages/1
    A->>DB: QRY-14 문서 조회 + 권한 검사
    DB-->>A: content, version = 2
    A-->>M: 편집 화면 (version 2)
    D->>A: GET /pages/1
    A->>DB: QRY-14
    DB-->>A: version = 2
    A-->>D: 편집 화면 (version 2)

    M->>A: POST /pages/1/edit (expectedVersion = 2)
    A->>DB: BEGIN
    A->>DB: QRY-15 UPDATE wiki_page SET version = version + 1<br/>WHERE page_id = 1 AND version = 2
    DB-->>A: 1 row (page 1 행 잠금 획득)

    D->>A: POST /pages/1/edit (expectedVersion = 2)
    A->>DB: BEGIN
    A->>DB: QRY-15 (같은 조건)
    Note over DB: 민지 트랜잭션이 끝날 때까지 대기

    A->>DB: QRY-12 INSERT page_revision (version 3)
    A->>DB: COMMIT
    A-->>M: 저장 완료 (version 3)

    DB-->>A: 0 rows (version이 이미 3)
    A->>DB: ROLLBACK
    A-->>D: 409 "민지님이 먼저 수정했습니다" + 최신 내용
```

### 3.3 시퀀스 다이어그램 2 — SC-03 가져오기 실패 시 롤백

```mermaid
sequenceDiagram
    autonumber
    actor H as 하준 (브라우저)
    participant A as TalkWiki 앱<br/>(ImportService)
    participant DB as PostgreSQL

    H->>A: POST /rooms/1/imports (broken_1503.txt)
    A->>A: SHA-256 계산, 줄 파싱 시작
    A->>DB: BEGIN (READ COMMITTED, lock_timeout 5s)
    A->>DB: QRY-21 방 멤버 확인
    DB-->>A: member_id = 4
    A->>DB: QRY-07 INSERT import_job (RUNNING)
    DB-->>A: job_id = 5
    loop 1,000줄씩
        A->>DB: QRY-08 batch INSERT chat_message
    end
    A->>A: 1503번째 줄 시간 파싱 실패 → 예외
    A->>DB: ROLLBACK
    Note over DB: 이미 넣은 1,502줄과 RUNNING 행 모두 취소

    A->>DB: BEGIN (REQUIRES_NEW)
    A->>DB: QRY-10 INSERT import_job (FAILED, "1503번째 줄 …")
    A->>DB: COMMIT
    A-->>H: 400 "1503번째 줄을 읽을 수 없습니다. 아무 메시지도 저장하지 않았습니다."
```

## 4. 시스템 구조

### 4.1 구성 요소

```
[브라우저] ──HTTP(폼)──▶ [Spring Boot 3.5 앱 (Java 21)] ──JDBC(PreparedStatement)──▶ [PostgreSQL 16]
                            │  Controller → Service(@Transactional) → Repository(JdbcTemplate)     └─ DB: talkwiki
                            │  Thymeleaf로 화면 렌더링                                              └─ 확장: pg_trgm
                            └─ 예외 발생 시 ROLLBACK, SQLState(23505, 23514, 40P01, 55P03)별 사용자 메시지
```

| 구성 요소 | 역할 | 사용 기술 |
|---|---|---|
| 웹 화면 | 로그인, 방·문서·검색·통계 화면 | Thymeleaf 3, HTML 폼 |
| 응용 프로그램 | 요청 처리, 카톡 파일 파싱, 트랜잭션 경계 설정, 권한 오류 처리 | Java 21, Spring Boot 3.5 (Gradle), Spring JDBC `JdbcTemplate` / `NamedParameterJdbcTemplate` (모든 SQL 직접 작성, JPA 미사용), BCrypt(spring-security-crypto) |
| DB 연결 | 커넥션 풀, 드라이버 | HikariCP (최대 5개 — 공지 "학생당 연결 5개 이하"), PostgreSQL JDBC 42.7 |
| 데이터베이스 | 데이터 저장, 제약조건·잠금·인덱스 | PostgreSQL 16, 확장 `pg_trgm`(부분 문자열 검색) |

### 4.2 테이블 구성

| 테이블 | 설명 | 기본키 | 외래키 | 주요 제약조건 (UNIQUE, CHECK, NOT NULL) |
|---|---|---|---|---|
| `users` | 사용자 | `user_id` | - | `UNIQUE(login_id)`, `CHECK (login_id ~ '^[a-z0-9_]{4,30}$')`, `password_hash NOT NULL` |
| `friendship` | 친구 관계 (한 쌍당 1행) | `(user_a_id, user_b_id)` | `user_a_id`, `user_b_id`, `requested_by` → `users` | `CHECK (user_a_id < user_b_id)`, `CHECK (status IN ('PENDING','ACCEPTED'))`, `CHECK ((status='ACCEPTED') = (accepted_at IS NOT NULL))` |
| `chat_room` | 단톡방 (= 위키 하나) | `room_id` | `created_by` → `users` | `UNIQUE(invite_code)`, `CHECK (length(trim(name)) > 0)` |
| `room_member` | 방 멤버와 카톡 닉네임 | `member_id` | `room_id` → `chat_room`, `user_id` → `users` | `UNIQUE(room_id, user_id)`, `UNIQUE(room_id, kakao_name)`, `CHECK (role IN ('OWNER','MEMBER'))` |
| `import_job` | 대화 가져오기 작업 기록 | `job_id` | `room_id` → `chat_room`, `uploaded_by` → `users` | 부분 UNIQUE `(room_id, file_hash) WHERE status <> 'FAILED'`, `CHECK (status IN ('RUNNING','DONE','FAILED'))`, `CHECK (status <> 'FAILED' OR error_message IS NOT NULL)` |
| `chat_message` | 가져온 카톡 메시지 | `message_id` | `(job_id, room_id)` → `import_job(job_id, room_id)` | `UNIQUE(job_id, line_no)`, `CHECK (line_no > 0)`, `sent_at`·`sender_name`·`content NOT NULL` |
| `wiki_page` | 위키 문서 (현재 버전 번호만 보관) | `page_id` | `room_id` → `chat_room`, `author_id` → `users` | `UNIQUE(room_id, title)`, `CHECK (visibility IN ('PRIVATE','FRIENDS','ROOM'))`, `CHECK (version >= 1)` |
| `page_revision` | 문서 버전별 본문 (수정 이력) | `revision_id` | `page_id` → `wiki_page`, `editor_id` → `users` | `UNIQUE(page_id, version)`, `CHECK (length(content) <= 50000)` |
| `page_source` | 문서의 근거 메시지 (N:M) | `(page_id, message_id)` | `page_id` → `wiki_page`, `message_id` → `chat_message`, `added_by` → `users` | - |

- 정규화 수준: **3NF**. 문서 본문은 `page_revision`에만 있고 `wiki_page`는 현재 버전 번호만 가진다(본문 중복 없음). 친구 관계는 작은 id를 `user_a_id`에 두어 (A,B)와 (B,A)가 중복 저장되지 않는다.
- 의도적 반정규화 1곳: `chat_message.room_id`는 `job_id`로 알 수 있는 값(이행 종속)이지만, 가장 자주 쓰는 "방·기간 검색" 인덱스 `(room_id, sent_at)`를 만들기 위해 둔다. 대신 `(job_id, room_id)` **복합 FK**로 작업의 방과 항상 같도록 DB가 강제하므로 불일치가 생길 수 없다.
- NULL 처리: `room_member.kakao_name`(카톡 닉네임 미등록 허용, UNIQUE는 NULL 여러 개 허용), `import_job`의 결과 컬럼(작업 종료 전), `friendship.accepted_at`(수락 전)만 NULL 허용. 나머지는 NOT NULL.
- 시각은 모두 `TIMESTAMPTZ`. 카톡 파일의 시각은 Asia/Seoul로 해석해 저장한다.

### 4.3 트랜잭션·동시성 처리

| 작업 | 트랜잭션 범위 (포함되는 질의 ID) | 격리 수준 · 잠금 방식 | 사용 이유 |
|---|---|---|---|
| 방 만들기 | QRY-03 ~ QRY-04 | READ COMMITTED | 방만 생기고 방장이 없는 상태를 막기 위해 함께 커밋 |
| 대화 가져오기 | QRY-21, QRY-07, QRY-08(batch), QRY-09 | READ COMMITTED + 부분 UNIQUE 인덱스 대기, `SET LOCAL lock_timeout = '5s'` | 한 줄이라도 틀리면 전체 취소(원자성). 같은 파일 동시 업로드는 UNIQUE 인덱스가 두 번째 트랜잭션을 기다리게 해서 한 번만 들어감 |
| 가져오기 실패 기록 | QRY-10 (별도 트랜잭션, `REQUIRES_NEW`) | READ COMMITTED | 본 트랜잭션은 롤백되어도 실패 사실은 남겨야 함 |
| 문서 작성 | QRY-21, QRY-11 ~ QRY-13 | READ COMMITTED | 문서·첫 이력·근거 연결이 함께 생겨야 함. 다른 방 메시지를 연결하려 하면 전체 롤백 |
| 문서 수정 | QRY-14, QRY-15, QRY-12 | READ COMMITTED + **낙관적 잠금**(버전 조건부 UPDATE) | 편집 화면을 몇 분씩 열어 두므로 그동안 `SELECT … FOR UPDATE`로 잠그면 다른 사람이 아무것도 못 함. 저장 순간에만 `version`을 비교해 갱신 손실 방지 |
| 방 통계 | QRY-23, QRY-24 | **REPEATABLE READ, READ ONLY** | 두 집계 사이에 가져오기가 커밋돼도 같은 스냅샷을 보므로 "보낸 사람별 합계 = 월별 합계"가 유지됨 |
| 친구 요청·수락 | QRY-19 / QRY-20 (각각 단일 문) | READ COMMITTED, `ON CONFLICT DO NOTHING`, 조건부 UPDATE | 서로 동시에 요청해도 PK가 한 행만 허용 |

- **왜 READ COMMITTED가 기본인가**: PostgreSQL에서 조건부 UPDATE(QRY-15)는 앞 트랜잭션이 끝나면 바뀐 행으로 WHERE를 다시 검사하므로, READ COMMITTED만으로도 "나중 저장은 0행"이 보장된다. SERIALIZABLE은 직렬화 실패(40001) 재시도가 모든 작업에 필요해 이득이 적다.
- **교착 상태 처리**: (1) 잠금 순서 규칙 — 모든 트랜잭션은 `wiki_page → page_revision → page_source`, `import_job → chat_message` 순으로만 쓴다. (2) 한 트랜잭션에서 잠그는 문서는 1개뿐이라 순환 대기가 생기기 어렵다. (3) 그래도 교착(40P01)이나 직렬화 실패(40001)가 나면 공통 재시도 헬퍼가 트랜잭션 전체를 최대 3번(100ms, 200ms, 400ms 대기) 다시 실행하고, 그래도 실패하면 "잠시 후 다시 시도" 메시지를 보낸다(`common/TxRetry.java`, 문서 작성·수정·가져오기에 적용). (4) **검증 TEST-11**: psql 두 세션이 문서 1·2를 반대 순서로 잠그면 PostgreSQL이 1초(`deadlock_timeout`) 뒤 한 세션만 `deadlock detected`(40P01)로 롤백하고 다른 세션은 COMMIT한다. 같은 순서로 잠그면 교착 없이 둘 다 COMMIT한다. 앱의 재시도는 `TxRetryTest`(JUnit 4개)로 확인했다.
- **SQL 인젝션 방지**: 모든 질의는 `?`/`:name` 파라미터 바인딩(PreparedStatement)으로 실행한다. 검색 키워드의 `\`, `%`, `_`는 앱에서 이스케이프한 뒤 바인딩한다.

### 4.4 인덱스

| 인덱스 | 테이블(컬럼) | 사용하는 질의 ID | 이유 |
|---|---|---|---|
| `idx_chat_message_room_sent` | `chat_message(room_id, sent_at)` | QRY-22, QRY-33, QRY-23, QRY-24 | 방 하나의 기간 검색·건수·집계. 2만 건 중 한 달치(약 2,300건)만 읽고, 역방향으로 읽으면 이미 최신순이라 LIMIT 20에서 멈춤 |
| `idx_chat_message_content_trgm` (GIN, pg_trgm) | `chat_message(content)` | QRY-22 | `ILIKE '%키워드%'`는 B-tree로 못 찾으므로 트라이그램 인덱스 사용 |
| `uq_import_job_room_file` (부분 UNIQUE) | `import_job(room_id, file_hash) WHERE status <> 'FAILED'` | QRY-07 | 같은 파일 중복 가져오기 방지 + 동시 업로드 직렬화. 실패 기록은 여러 개 허용 |
| `idx_wiki_page_room` | `wiki_page(room_id)` | QRY-17 | 방별 문서 목록 |
| UNIQUE 제약이 만드는 인덱스 | `room_member(room_id, user_id)`, `page_revision(page_id, version)`, `users(login_id)`, `chat_room(invite_code)` | QRY-02, 05, 14, 16, 21 | 멤버 확인, 현재 버전 본문 JOIN, 로그인 |
| `idx_room_member_user`, `idx_friendship_user_b`, `idx_page_source_message` | FK 컬럼 | (FK 검사) | 부모 행 삭제 시 CASCADE 검사가 전체 스캔하지 않도록. "내 방 목록"(QRY-25)·"친구 목록"(QRY-30)에서도 사용 |

- **성능 확인 방법 (TEST-06)**: 인덱스 삭제 → `ANALYZE` → `BEGIN; EXPLAIN ANALYZE <QRY-22>; ROLLBACK;`을 5회 실행해 평균 → 인덱스 생성 → `ANALYZE` → 같은 절차 5회. 한 번의 실행 시간이 아니라 평균과 실행 계획(Seq Scan → Index Scan Backward) 변화로 비교한다.
- v3 QRY-22(`ORDER BY sent_at DESC, message_id DESC LIMIT 20 OFFSET …`)의 실행 계획: `Incremental Sort (Presorted Key: sent_at)` ← `Index Scan Backward using idx_chat_message_room_sent`.
- 측정 결과(5회 평균, v3 QRY-22): 실습 서버(PostgreSQL 16.14) 2만 건 6.01 → 2.01ms(3.0배), +20만 건 18.98 → 2.21ms(**8.6배**) / 로컬(PostgreSQL 16.16) 2.55 → 0.61ms(4.2배), +20만 건 12.69 → 0.61ms(**20.9배**). 인덱스 없을 때 `Parallel Seq Scan`이 약 22만 행을 걸러 내고 정렬까지 하지만, 인덱스가 있으면 `Index Scan Backward`가 4월 범위만 시간 역순으로 읽어 20건을 채우면 멈춘다(버퍼 8,341 → 29). 환경·분석은 `docs/verification-report.md` 4장.

### 4.5 실행 환경과 초기화 절차

- PostgreSQL 버전: 16 (확장 `pg_trgm`, seed에서만 `pgcrypto` 사용 — 둘 다 기본 배포판의 contrib)
- 응용 프로그램: Java 21, Spring Boot 3.5, Gradle
- 스키마 생성: `createdb talkwiki && psql -d talkwiki -f db/schema.sql`
- 초기 데이터 입력: `psql -d talkwiki -f db/seed.sql` (사용자 5명, 방 2개, 메시지 22,000건, 문서 3개 — 모두 가짜 데이터, 마지막에 `ANALYZE` 실행)
- 프로그램 실행: `./gradlew bootRun` → `http://localhost:8080` 접속, 테스트 계정 `seungyeon` / `password1`
- 접속 정보: `src/main/resources/application.yml`의 `spring.datasource.url = ${DB_URL:jdbc:postgresql://localhost:5432/talkwiki}` (환경변수로 바꿈)
- **실습 서버 실행 (v2)**: http://203.252.136.17:60418
  - 서버에 Java가 없어 홈 폴더의 JRE 21로 `nohup java -jar talkwiki.jar` 실행 (`~/talkwiki/run.sh`)
  - DB: 실습 서버 PostgreSQL 16.14. 앱은 서버 안에서 공지(12/16)대로 `jdbc:postgresql://127.0.0.1:5433/shinisme`(DB·사용자 = 서버 아이디)로 접속, 서버 밖(맥의 테스트 스크립트)에서는 `203.252.136.17:15433`. 초기 비밀번호는 공지대로 바꿨고, 새 비밀번호는 서버의 `server.env`(권한 600)에만 두고 깃에 올리지 않음
  - 연결 풀: `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=5` (application.yml 기본값도 5)
  - 자동 재시작: crontab에 5분마다 `/login` 헬스체크 → 응답 없으면 `run.sh`, 그리고 `@reboot` 때 `run.sh`
  - 초기화: `~/talkwiki/reset.sh` = `schema.sql` → `seed.sql` (TEST-10 절차와 같음)
  - 시연용으로 `IMPORT_BATCH_DELAY_MS=300`(1,000줄마다 0.3초 쉼)을 켜서 5만 줄 가져오기 도중 중단을 보여 줄 수 있게 함

## 5. 역할 분담

| 팀원 | 담당 |
|---|---|
| 신승연 | 1인 팀 — 전체 담당. 요구사항·시나리오 작성, ERD·스키마 설계(REQ-01 ~ REQ-13), 백엔드 구현(FEAT-01 ~ FEAT-09, FUNC-01 ~ FUNC-16), Thymeleaf 화면, 테스트(TEST-01 ~ TEST-12)와 시연 준비, 실습 서버 배포 |

## 6. 기타 메모

**상태 정의** (입력이 막히는 상태 포함)

```mermaid
stateDiagram-v2
    direction LR
    state "import_job" as IJ {
        [*] --> RUNNING: 업로드 (QRY-07)
        RUNNING --> DONE: 모든 줄 저장 후 COMMIT (QRY-09)
        RUNNING --> [*]: 오류·중단 → ROLLBACK (행 자체가 사라짐)
        [*] --> FAILED: 롤백 후 실패 기록 (QRY-10)
        DONE --> DONE: 같은 파일 재업로드 거부
    }
    state "friendship" as FR {
        [*] --> PENDING: 요청 (QRY-19)
        PENDING --> ACCEPTED: 받은 사람이 수락 (QRY-20)
    }
```

- RUNNING은 가져오기 트랜잭션 안에서만 존재하므로 다른 사용자에게는 보이지 않는다(커밋 전). 그래서 서버가 죽어도 "영원히 RUNNING"인 작업이 남지 않는다.
- 카톡 내보내기 지원 형식(1차): PC 버전 txt — 날짜 구분선 `--------------- 2026년 11월 28일 토요일 ---------------`과 메시지 줄 `[김민지] [오후 9:15] 내용`. 날짜·시간·보낸 사람 형식이 깨진 줄은 오류, `[`로 시작하지 않는 줄은 앞 메시지의 이어지는 줄로 처리한다.
- 개인정보: 저장소와 시연에는 직접 만든 가짜 대화만 사용한다.
- 방 통계 화면(QRY-23·24, REPEATABLE READ)은 아래와 같이 "보낸 사람별 합계 = 월별 합계"를 화면에서 바로 확인한다.

![통계](images/19_stats.png)

- 2차 이후 확장(수업 범위 밖): Claude API로 대화에서 위키 초안 생성, pgvector 기반 "위키에게 물어보기", Docker 배포.

## 7. 테스트 결과 요약 (v3)

| 환경 | 자동 점검 (`tests/e2e.sh`) | 동시성·중단 (`tests/concurrency.sh`) | 결과 파일 |
|---|---|---|---|
| 로컬 (macOS, PostgreSQL 16) 2026-12-13 | 41 / 41 통과 | 11 / 11 통과 | `tests/results/test-run-2026-12-13.txt` |
| 실습 서버 (203.252.136.17) 2026-12-16 | 41 / 41 통과 | 11 / 11 통과 | `tests/results/test-run-2026-12-16-server.txt` |
| 실습 서버 2026-12-17 (공지 반영, TEST-11) | 41 / 41 통과 | **17 / 17 통과** (TEST-11 교착 6개 추가) + JUnit `TxRetryTest` 4 / 4 | (같은 파일 이전 판, 깃 이력) |
| 실습 서버 2026-12-17 (v3 정렬·페이지 배포 후 최종) | **53 / 53 통과** (TEST-12 12개 추가) | **17 / 17 통과** + 무결성 `tests/integrity.sh` **19 / 19** + JUnit 4 / 4 | `tests/results/test-run-2026-12-17-server.txt` |

- TEST-01 ~ TEST-12의 실제 결과·통과 여부는 `TalkWiki_spec.xlsx` Test 시트에 있다.
- TEST-06(인덱스, v3 QRY-22 재측정): 실습 서버 2만 건 6.01 → 2.01ms(3.0배), 20만 건 추가 시 18.98 → 2.21ms(8.6배) / 로컬 2.55 → 0.61ms(4.2배), 12.69 → 0.61ms(20.9배). 각 5회 평균, Seq Scan → `idx_chat_message_room_sent` Index Scan Backward.
- 정상·실패·동시성·인덱스 검증을 화면+질의 결과로 모은 보고서: `docs/verification-report.md` (F1~F5)
- 시연 대본과 장면별 확인 SQL: `docs/demo-script.md`
