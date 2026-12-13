package com.talkwiki.imports;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.talkwiki.common.Errors.ImportFormatException;

/**
 * 카카오톡 PC "대화 내보내기" txt 파서 (user-scenario 6. 기타 메모).
 *
 * <pre>
 * 정통 24학번 동기방 님과 카카오톡 대화          ← 첫 날짜 구분선 전까지는 머리말(무시)
 * 저장한 날짜 : 2026-11-30 14:02:11
 *
 * --------------- 2026년 11월 28일 토요일 ---------------
 * [김민지] [오후 9:15] 시험 범위 12주차까지래
 * 이어지는 줄                                     ← '['로 시작하지 않으면 앞 메시지에 붙임
 * </pre>
 *
 * 날짜·시간·보낸 사람 형식이 깨진 줄은 ImportFormatException(줄 번호 포함).
 * 메시지는 다 읽은 뒤가 아니라 한 개씩 sink로 넘긴다 → 호출한 쪽이 1,000건씩 batch INSERT하다가
 * 1,503번째 줄에서 예외가 나면 앞부분이 이미 DB에 들어간 상태에서 ROLLBACK되는 것을 시연할 수 있다.
 */
public final class KakaoParser {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final Pattern DATE_LINE =
            Pattern.compile("^-{5,}\\s*(\\d{4})년 (\\d{1,2})월 (\\d{1,2})일 \\S+요일\\s*-{5,}$");
    private static final Pattern MESSAGE_LINE =
            Pattern.compile("^\\[([^\\]]{1,30})\\] \\[(오전|오후) (\\d{1,2}):(\\d{2})\\] ?(.*)$");

    public record ParsedMessage(int lineNo, OffsetDateTime sentAt, String senderName, String content) {
    }

    public record Result(int totalLines, int messageCount) {
    }

    private KakaoParser() {
    }

    public static Result parse(byte[] file, Consumer<ParsedMessage> sink) {
        String text = new String(file, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }
        String[] lines = text.split("\r?\n", -1);
        int totalLines = lines.length;
        if (totalLines > 0 && lines[totalLines - 1].isEmpty()) {
            totalLines--;                       // 파일 끝 줄바꿈
        }

        LocalDate currentDate = null;
        Pending pending = null;
        int count = 0;

        for (int i = 0; i < totalLines; i++) {
            int lineNo = i + 1;
            String line = lines[i];

            if (line.startsWith("-----")) {
                Matcher d = DATE_LINE.matcher(line.trim());
                if (!d.matches()) {
                    throw new ImportFormatException(lineNo, "날짜 구분선 형식 오류: " + abbreviate(line));
                }
                try {
                    currentDate = LocalDate.of(Integer.parseInt(d.group(1)), Integer.parseInt(d.group(2)),
                            Integer.parseInt(d.group(3)));
                } catch (RuntimeException e) {
                    throw new ImportFormatException(lineNo, "날짜 형식 오류: " + abbreviate(line));
                }
                count += flush(pending, sink);
                pending = null;
                continue;
            }

            if (currentDate == null) {
                continue;                       // 머리말
            }

            if (line.startsWith("[")) {
                Matcher m = MESSAGE_LINE.matcher(line);
                if (!m.matches()) {
                    throw new ImportFormatException(lineNo, "보낸 사람·시간 형식 오류: " + abbreviate(line));
                }
                int hour = Integer.parseInt(m.group(3));
                int minute = Integer.parseInt(m.group(4));
                if (hour < 1 || hour > 12 || minute > 59) {
                    throw new ImportFormatException(lineNo,
                            "시간 형식 오류: " + m.group(2) + " " + m.group(3) + ":" + m.group(4));
                }
                int hour24 = (hour % 12) + ("오후".equals(m.group(2)) ? 12 : 0);
                OffsetDateTime sentAt = LocalDateTime.of(currentDate, java.time.LocalTime.of(hour24, minute))
                        .atZone(SEOUL).toOffsetDateTime();
                count += flush(pending, sink);
                pending = new Pending(lineNo, sentAt, m.group(1).trim(), new StringBuilder(m.group(5)));
                continue;
            }

            // '['로 시작하지 않는 줄: 앞 메시지의 이어지는 줄 (입장/퇴장 같은 시스템 줄도 여기에 붙음)
            if (pending != null) {
                pending.content.append('\n').append(line);
            }
        }
        count += flush(pending, sink);
        return new Result(totalLines, count);
    }

    private static int flush(Pending p, Consumer<ParsedMessage> sink) {
        if (p == null) {
            return 0;
        }
        String content = p.content.toString().stripTrailing();
        if (content.length() > 10_000) {
            throw new ImportFormatException(p.lineNo, "메시지가 너무 깁니다(10,000자 초과)");
        }
        sink.accept(new ParsedMessage(p.lineNo, p.sentAt, p.sender, content));
        return 1;
    }

    private static String abbreviate(String s) {
        return s.length() <= 60 ? s : s.substring(0, 60) + "…";
    }

    private static final class Pending {
        final int lineNo;
        final OffsetDateTime sentAt;
        final String sender;
        final StringBuilder content;

        Pending(int lineNo, OffsetDateTime sentAt, String sender, StringBuilder content) {
            this.lineNo = lineNo;
            this.sentAt = sentAt;
            this.sender = sender;
            this.content = content;
        }
    }
}
