package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ChecklistItemMapper;
import com.uuorb.journal.mapper.ChecklistTripMapper;
import com.uuorb.journal.model.ChecklistItem;
import com.uuorb.journal.model.ChecklistTrip;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

@Service
public class ChecklistService {

    private static final DateTimeFormatter DISPLAY_TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ChecklistTripMapper tripMapper;
    private final ChecklistItemMapper itemMapper;

    public ChecklistService(
        ChecklistTripMapper tripMapper,
        ChecklistItemMapper itemMapper
    ) {
        this.tripMapper = tripMapper;
        this.itemMapper = itemMapper;
    }

    public List<TripChecklistVO> listTrips(String userId) {
        return tripMapper.selectByUserId(userId).stream()
            .filter(item -> item.getDeletedAt() == null)
            .map(this::toTripVO)
            .toList();
    }

    public TripChecklistVO currentTrip(String userId) {
        ChecklistTrip trip = tripMapper.selectCurrentByUserId(userId);
        return trip == null ? null : toTripVO(trip);
    }

    public TripChecklistVO getTrip(String userId, Integer tripId) throws CustomException {
        if (tripId == null || tripId <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        ChecklistTrip trip = tripMapper.selectByIdAndUserId(tripId, userId);
        if (trip == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return toTripVO(trip);
    }

    @Transactional(rollbackFor = Exception.class)
    public TripChecklistVO createTrip(String userId, TripChecklistVO request) throws CustomException {
        String name = required(request == null ? null : request.getName(), 128);
        Integer userIdRow = tripMapper.lockUserRow(userId);
        if (userIdRow == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        boolean isCurrent = tripMapper.countActiveByUserId(userId) == 0;
        ChecklistTrip trip = ChecklistTrip.builder()
            .userId(userId)
            .name(name)
            .current(isCurrent)
            .build();
        tripMapper.insert(trip);
        return toTripVO(trip);
    }

    public List<ChecklistItemVO> listItems(String userId) {
        return itemMapper.selectByUserId(userId).stream()
            .filter(item -> item.getDeletedAt() == null)
            .map(this::toItemVO)
            .toList();
    }

    public ChecklistItemVO createItem(String userId, ChecklistItemVO request) throws CustomException {
        ChecklistItem item = toItemEntity(userId, request);
        itemMapper.insert(item);
        ChecklistItem created = itemMapper.selectByIdAndUserId(item.getId(), userId);
        if (created == null) {
            throw new CustomException(ResultStatus.GENERAL_ERROR);
        }
        return toItemVO(created);
    }

    public ChecklistItemVO updateItem(String userId, ChecklistItemVO request) throws CustomException {
        if (request == null || request.getId() == null || request.getId() <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }

        ChecklistItem item = toItemEntity(userId, request);
        item.setId(request.getId());
        if (itemMapper.updateByIdAndUserId(item) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        ChecklistItem updated = itemMapper.selectByIdAndUserId(request.getId(), userId);
        if (updated == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return toItemVO(updated);
    }

    public void deleteItem(String userId, Integer id) throws CustomException {
        if (id == null || id <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        if (itemMapper.softDeleteByIdAndUserId(id, userId) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
    }

    private ChecklistItem toItemEntity(String userId, ChecklistItemVO request) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String category = optional(request.getCategory(), 64);
        return ChecklistItem.builder()
            .userId(userId)
            .name(required(request.getName(), 128))
            .category(category == null ? "其它" : category)
            .icon(optional(request.getIcon(), 64))
            .img(optional(request.getImg(), 1024))
            .build();
    }

    private TripChecklistVO toTripVO(ChecklistTrip trip) {
        return TripChecklistVO.builder()
            .id(trip.getId())
            .name(trip.getName())
            .current(Boolean.TRUE.equals(trip.getCurrent()))
            .itemList(List.of())
            .build();
    }

    private ChecklistItemVO toItemVO(ChecklistItem item) {
        return ChecklistItemVO.builder()
            .id(item.getId())
            .userId(item.getUserId())
            .name(Objects.toString(item.getName(), ""))
            .category(Objects.toString(item.getCategory(), "其它"))
            .icon(item.getIcon())
            .img(item.getImg())
            .createTime(formatTime(item.getCreateTime()))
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

    private String formatTime(LocalDateTime value) {
        return value == null ? "" : DISPLAY_TIME.format(value);
    }
}
