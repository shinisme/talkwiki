"""시연·테스트용 가짜 카톡 '대화 내보내기' 파일을 만든다 (실제 대화 아님).

    python3 tests/make_samples.py

만드는 파일 (tests/ 폴더):
  KakaoTalk_정통24_1130.txt   1,250줄 정상 파일 (SC-01, TEST-04 같은 파일 동시 업로드)
  broken_1503.txt            3,000줄, 1503번째 줄 시간이 '오후 25:61' (SC-03(a), TEST-02)
  big_50000.txt              50,000줄 정상 파일 (SC-03(b), TEST-03 중단 시연)
"""
import datetime
import os

HERE = os.path.dirname(os.path.abspath(__file__))
WEEK = "월화수목금토일"
SENDERS = ["신승연", "김민지", "이도윤", "박하준", "정유나"]
CHATTER = ["ㅋㅋㅋㅋ", "오늘 수업 휴강인가요?", "점심 뭐 먹지", "넵 확인했습니다",
           "내일 몇 시에 만나?", "사진 보냈어요", "고생하셨습니다", "ㅇㅋ", "데베체 과제 다 했어?"]


def divider(d):
    return f"--------------- {d.year}년 {d.month}월 {d.day}일 {WEEK[d.weekday()]}요일 ---------------"


def clock(dt):
    h = dt.hour % 12 or 12
    return f"{'오전' if dt.hour < 12 else '오후'} {h}:{dt.minute:02d}"


def build(n_lines, start, step_min, tag, broken_line=None):
    """정확히 n_lines줄짜리 내보내기 텍스트. 날짜가 바뀌면 구분선 줄이 들어간다."""
    lines = [f"정통 24학번 동기방 님과 카카오톡 대화", f"저장한 날짜 : {start:%Y-%m-%d} 23:59:00", ""]
    t = start
    cur_date = None
    i = 0
    while len(lines) < n_lines:
        if t.date() != cur_date:
            cur_date = t.date()
            lines.append(divider(cur_date))
            continue
        sender = SENDERS[i % len(SENDERS)]
        if i % 97 == 11:
            body = f"시험 범위 {i % 12 + 1}주차까지래 ({tag})"
        elif i % 61 == 7:
            body = f"[공지] 이번 달 회비 {10000 + (i % 7) * 1000}원 카뱅 3333-01-1234567로 보내주세요"
        elif i % 53 == 5:
            lines.append(f"[{sender}] [{clock(t)}] MT 준비물 정리해 봄")
            if len(lines) < n_lines:
                lines.append("- 수건, 세면도구")          # '['로 시작하지 않는 이어지는 줄
            i += 1
            t += datetime.timedelta(minutes=step_min)
            continue
        else:
            body = CHATTER[i % len(CHATTER)] + f" #{tag}{i}"
        lines.append(f"[{sender}] [{clock(t)}] {body}")
        i += 1
        t += datetime.timedelta(minutes=step_min)
    lines = lines[:n_lines]
    if broken_line:
        lines[broken_line - 1] = "[김민지] [오후 25:61] 이 줄은 시간이 깨져 있음"
    return "\n".join(lines) + "\n"


def write(name, text):
    path = os.path.join(HERE, name)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)
    print(f"{name}: {text.count(chr(10)):,}줄")


if __name__ == "__main__":
    write("KakaoTalk_정통24_1130.txt",
          build(1250, datetime.datetime(2026, 11, 20, 9, 0), 13, "a"))
    write("broken_1503.txt",
          build(3000, datetime.datetime(2026, 12, 1, 9, 0), 7, "b", broken_line=1503))
    write("big_50000.txt",
          build(50000, datetime.datetime(2026, 12, 2, 0, 0), 1, "c"))
