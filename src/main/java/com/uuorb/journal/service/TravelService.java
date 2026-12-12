package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.TravelVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.TravelMapper;
import com.uuorb.journal.model.Travel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class TravelService {

    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern TIME_PATTERN = Pattern.compile("^(?:[01]\\d|2[0-3]):[0-5]\\d$");
    private static final Set<String> TRAVEL_TYPES = Set.of("Train", "Flight");

    private final TravelMapper mapper;

    public TravelService(TravelMapper mapper) {
        this.mapper = mapper;
    }

    public List<TravelVO> list(String userId) {
        return mapper.selectByUserId(userId).stream()
                .filter(item -> item.getDeletedAt() == null)
                .map(this::toVO)
                .toList();
    }

    public TravelVO create(String userId, TravelVO request) throws CustomException {
        Travel travel = toEntity(userId, request);
        Integer maxIndexOrder = mapper.selectMaxIndexOrder(userId);
        travel.setId(null);
        travel.setIndexOrder(maxIndexOrder == null ? 0 : maxIndexOrder + 1);
        mapper.insert(travel);
        return toVO(travel);
    }

    public TravelVO update(String userId, TravelVO request) throws CustomException {
        if (request == null || request.getId() == null || request.getId() <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        Travel travel = toEntity(userId, request);
        travel.setId(request.getId());
        if (mapper.updateByIdAndUserId(travel) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        Travel updated = mapper.selectByIdAndUserId(request.getId(), userId);
        if (updated == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return toVO(updated);
    }

    public void delete(String userId, Integer id) throws CustomException {
        if (id == null || id <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        if (mapper.softDeleteByIdAndUserId(id, userId) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void reorder(String userId, List<TravelVO> ordered) throws CustomException {
        if (ordered == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        List<Integer> requestedIds = new ArrayList<>(ordered.size());
        for (TravelVO item : ordered) {
            if (item == null || item.getId() == null || item.getId() <= 0) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            requestedIds.add(item.getId());
        }
        if (new HashSet<>(requestedIds).size() != requestedIds.size()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        List<Integer> currentIds = mapper.selectActiveIdsForUpdate(userId);
        if (currentIds == null) {
            currentIds = List.of();
        }
        if (currentIds.size() != requestedIds.size()
                || !new LinkedHashSet<>(currentIds).equals(new LinkedHashSet<>(requestedIds))) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        if (requestedIds.isEmpty()) {
            return;
        }

        List<Travel> updates = new ArrayList<>(requestedIds.size());
        for (int index = 0; index < requestedIds.size(); index++) {
            updates.add(Travel.builder()
                    .id(requestedIds.get(index))
                    .indexOrder(index)
                    .build());
        }
        mapper.updateOrder(userId, updates);
    }

    private Travel toEntity(String userId, TravelVO request) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        String type = required(request.getType(), 16);
        if (!TRAVEL_TYPES.contains(type)) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        TravelVO.TransportVO transport = request.getTransport();
        TravelVO.DepartureVO departure = request.getDeparture();
        TravelVO.ArrivalVO arrival = request.getArrival();
        TravelVO.FinanceVO finance = request.getFinance();
        TravelVO.MetaVO meta = request.getMeta();
        if (transport == null || departure == null || arrival == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        String status = optional(request.getStatus(), 32);
        if (status == null) {
            status = "Pending";
        }

        String depDateValue = required(departure.getDate(), 10);
        String depTimeValue = required(departure.getTime(), 5);
        String arrTimeValue = required(arrival.getTime(), 5);
        LocalDate depDate = parseDate(depDateValue);
        LocalTime depTime = parseTime(depTimeValue);
        LocalTime arrTime = parseTime(arrTimeValue);

        Integer dayDiff = arrival.getDayDiff() == null ? 0 : arrival.getDayDiff();
        if (dayDiff < 0 || dayDiff > 7) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        return Travel.builder()
                .userId(userId)
                .type(type)
                .status(status)
                .transportNumber(required(transport.getNumber(), 64))
                .transportDuration(valueOrEmpty(optional(transport.getDuration(), 32)))
                .depCity(required(departure.getCity(), 64))
                .depStation(optional(departure.getStationAirport(), 128))
                .depTime(depTime)
                .depDate(depDate)
                .depGate(optional(departure.getGatePlatform(), 64))
                .arrCity(required(arrival.getCity(), 64))
                .arrStation(optional(arrival.getStationAirport(), 128))
                .arrTime(arrTime)
                .dayDiff(dayDiff)
                .seatClass(finance == null ? null : optional(finance.getSeatClass(), 64))
                .seatDetail(finance == null ? null : optional(finance.getSeatDetail(), 64))
                .remark(meta == null ? null : optional(meta.getRemark(), 512))
                .build();
    }

    private TravelVO toVO(Travel travel) {
        TravelVO.TransportVO transport = TravelVO.TransportVO.builder()
                .number(valueOrEmpty(travel.getTransportNumber()))
                .duration(valueOrEmpty(travel.getTransportDuration()))
                .build();
        TravelVO.DepartureVO departure = TravelVO.DepartureVO.builder()
                .city(valueOrEmpty(travel.getDepCity()))
                .stationAirport(travel.getDepStation())
                .time(travel.getDepTime() == null ? "00:00" : travel.getDepTime().toString())
                .date(travel.getDepDate() == null ? "" : travel.getDepDate().toString())
                .gatePlatform(travel.getDepGate())
                .build();
        TravelVO.ArrivalVO arrival = TravelVO.ArrivalVO.builder()
                .city(valueOrEmpty(travel.getArrCity()))
                .stationAirport(travel.getArrStation())
                .time(travel.getArrTime() == null ? "00:00" : travel.getArrTime().toString())
                .dayDiff(travel.getDayDiff() == null ? 0 : travel.getDayDiff())
                .build();
        TravelVO.FinanceVO finance = TravelVO.FinanceVO.builder()
                .seatClass(travel.getSeatClass())
                .seatDetail(travel.getSeatDetail())
                .build();
        TravelVO.MetaVO meta = TravelVO.MetaVO.builder()
                .remark(travel.getRemark())
                .build();

        return TravelVO.builder()
                .id(travel.getId())
                .type(valueOrEmpty(travel.getType()))
                .status(travel.getStatus() == null ? "Pending" : travel.getStatus())
                .indexOrder(travel.getIndexOrder() == null ? 0 : travel.getIndexOrder())
                .transport(transport)
                .departure(departure)
                .arrival(arrival)
                .finance(finance)
                .meta(meta)
                .build();
    }

    private String required(String value, int maxLength) throws CustomException {
        String normalized = optional(value, maxLength);
        if (normalized == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return normalized;
    }

    private String optional(String value, int maxLength) throws CustomException {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > maxLength) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return normalized;
    }

    private String valueOrEmpty(String value) {
        return Objects.toString(value, "");
    }

    private LocalDate parseDate(String value) throws CustomException {
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
    }

    private LocalTime parseTime(String value) throws CustomException {
        if (!TIME_PATTERN.matcher(value).matches()) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
    }
}
