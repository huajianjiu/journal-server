package com.uuorb.journal.service;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.model.llm.ChatMessage;
import com.uuorb.journal.util.DeepSeekUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class TravelImageParseService {

    static final String TRAVEL_IMAGE_PROMPT = """
        你是交通行程票据识别器。识别图片中的车票、机票或行程订单。
        只输出一个 JSON 对象，不要解释，不要使用 Markdown。
        看不清或图片中没有的字段返回空字符串，绝对不要猜测。

        必须输出：
        {
          "type": "Train 或 Flight",
          "status": "Pending",
          "transport": {
            "number": "车次或航班号",
            "duration": "图片明确显示的时长，否则为空"
          },
          "departure": {
            "city": "出发城市",
            "station_airport": "出发站或机场",
            "time": "HH:mm",
            "date": "yyyy-MM-dd",
            "gate_platform": "站台或登机口，否则为空"
          },
          "arrival": {
            "city": "到达城市",
            "station_airport": "到达站或机场",
            "time": "HH:mm",
            "day_diff": 0
          },
          "finance": {
            "seat_class": "席别或舱位，否则为空",
            "seat_detail": "座位号，否则为空"
          },
          "meta": {
            "remark": ""
          }
        }

        规则：
        - 铁路票用 Train，机票或机场相关票用 Flight。
        - 到达标记“次日”“+1天”时 day_diff=1。
        - 日期补零为 yyyy-MM-dd，时间补零为 HH:mm。
        - 不确定车辆类型时，根据车次/航班号、站/机场等明确线索判断。
        - 不要在 remark 中复制整张票，只保留对出行有用的额外信息。
        """;

    private static final Pattern DATE_PATTERN = Pattern.compile(
        "^(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?(?:\\s.*)?$"
    );
    private static final Pattern COMPACT_DATE_PATTERN = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})$");
    private static final Pattern TIME_PATTERN = Pattern.compile("(?<!\\d)(\\d{1,2})[:：](\\d{2})(?!\\d)");

    private final DeepSeekUtils deepSeekUtils;
    private final String model;

    public TravelImageParseService(
        DeepSeekUtils deepSeekUtils,
        @Value("${deepseek.model:deepseek-flash}") String model
    ) {
        this.deepSeekUtils = deepSeekUtils;
        this.model = model;
    }

    public TravelVO parse(byte[] imageBytes, String mimeType) throws CustomException {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        ChatMessage message;
        try {
            message = deepSeekUtils.chatVision(model, TRAVEL_IMAGE_PROMPT, imageBytes, mimeType);
        } catch (Exception e) {
            log.warn("行程图片视觉调用失败: model={}, reason={}", model, e.getClass().getSimpleName());
            throw new CustomException(ResultStatus.AI_TRAVEL_PARSE_FAILED);
        }

        JSONObject raw = extractJson(message == null ? null : message.getContent());
        if (raw == null || !hasMeaningfulTravelData(raw)) {
            throw new CustomException(ResultStatus.AI_TRAVEL_NOT_RECOGNIZED);
        }
        return normalize(raw);
    }

    private TravelVO normalize(JSONObject raw) {
        JSONObject transport = object(raw.get("transport"));
        JSONObject departure = object(raw.get("departure"));
        JSONObject arrival = object(raw.get("arrival"));
        JSONObject finance = object(raw.get("finance"));
        JSONObject meta = object(raw.get("meta"));

        String arrivalTimeRaw = text(arrival, "time", 32);
        int dayDiff = normalizeDayDiff(arrival, arrivalTimeRaw);
        String type = normalizeType(text(raw, "type", 16));

        return TravelVO.builder()
            .id(null)
            .indexOrder(null)
            .type(type)
            .status("Pending")
            .transport(TravelVO.TransportVO.builder()
                .number(text(transport, "number", 64))
                .duration(text(transport, "duration", 32))
                .build())
            .departure(TravelVO.DepartureVO.builder()
                .city(text(departure, "city", 64))
                .stationAirport(text(departure, "station_airport", 128))
                .time(normalizeTime(text(departure, "time", 32)))
                .date(normalizeDate(text(departure, "date", 32)))
                .gatePlatform(text(departure, "gate_platform", 64))
                .build())
            .arrival(TravelVO.ArrivalVO.builder()
                .city(text(arrival, "city", 64))
                .stationAirport(text(arrival, "station_airport", 128))
                .time(normalizeTime(arrivalTimeRaw))
                .dayDiff(dayDiff)
                .build())
            .finance(TravelVO.FinanceVO.builder()
                .seatClass(text(finance, "seat_class", 64))
                .seatDetail(text(finance, "seat_detail", 64))
                .build())
            .meta(TravelVO.MetaVO.builder()
                .remark(text(meta, "remark", 512))
                .build())
            .build();
    }

    private boolean hasMeaningfulTravelData(JSONObject raw) {
        JSONObject transport = object(raw.get("transport"));
        JSONObject departure = object(raw.get("departure"));
        JSONObject arrival = object(raw.get("arrival"));
        return StrUtil.isNotBlank(text(transport, "number", 64))
            || StrUtil.isNotBlank(text(departure, "date", 32))
            || StrUtil.isNotBlank(text(departure, "time", 32))
            || StrUtil.isNotBlank(text(departure, "city", 64))
            || StrUtil.isNotBlank(text(arrival, "time", 32))
            || StrUtil.isNotBlank(text(arrival, "city", 64));
    }

    private JSONObject extractJson(String content) {
        if (StrUtil.isBlank(content)) {
            return null;
        }
        String cleaned = content.trim();
        if (cleaned.startsWith("```")) {
            int firstLineEnd = cleaned.indexOf('\n');
            if (firstLineEnd >= 0) {
                cleaned = cleaned.substring(firstLineEnd + 1);
            }
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.substring(0, cleaned.length() - 3);
            }
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return JSON.parseObject(cleaned.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject object(Object value) {
        return value instanceof JSONObject object ? object : null;
    }

    private String text(JSONObject object, String key, int maxLength) {
        if (object == null) {
            return "";
        }
        Object value = object.get(key);
        if (value == null) {
            return "";
        }
        String normalized = value.toString().trim();
        return normalized.length() <= maxLength ? normalized : normalized.substring(0, maxLength);
    }

    private String normalizeType(String value) {
        return "Flight".equalsIgnoreCase(value) ? "Flight" : "Train";
    }

    private String normalizeDate(String value) {
        if (StrUtil.isBlank(value)) {
            return "";
        }
        Matcher matcher = DATE_PATTERN.matcher(value);
        if (!matcher.matches()) {
            matcher = COMPACT_DATE_PATTERN.matcher(value);
        }
        if (!matcher.matches()) {
            return "";
        }
        try {
            int year = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            int day = Integer.parseInt(matcher.group(3));
            return LocalDate.of(year, month, day).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String normalizeTime(String value) {
        Matcher matcher = TIME_PATTERN.matcher(value == null ? "" : value);
        if (!matcher.find()) {
            return "";
        }
        try {
            int hour = Integer.parseInt(matcher.group(1));
            int minute = Integer.parseInt(matcher.group(2));
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return "";
            }
            return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
        } catch (NumberFormatException e) {
            return "";
        }
    }

    private int normalizeDayDiff(JSONObject arrival, String rawTime) {
        int dayDiff = 0;
        if (arrival != null && arrival.get("day_diff") != null) {
            try {
                dayDiff = Integer.parseInt(arrival.get("day_diff").toString().trim());
            } catch (NumberFormatException ignored) {
                dayDiff = 0;
            }
        }
        if (dayDiff < 0 || dayDiff > 7) {
            dayDiff = 0;
        }
        if (rawTime != null
            && (rawTime.contains("次日") || rawTime.contains("翌日") || rawTime.contains("+1"))) {
            dayDiff = Math.max(dayDiff, 1);
        }
        return dayDiff;
    }
}
