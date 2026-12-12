package com.uuorb.journal.service;

import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateVO;
import com.uuorb.journal.controller.vo.TemplateInstantiateVO;
import com.uuorb.journal.controller.vo.TripChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.mapper.ChecklistItemMapper;
import com.uuorb.journal.mapper.ChecklistTemplateItemMapper;
import com.uuorb.journal.mapper.ChecklistTemplateMapper;
import com.uuorb.journal.mapper.ChecklistTripItemMapper;
import com.uuorb.journal.mapper.ChecklistTripMapper;
import com.uuorb.journal.model.ChecklistItem;
import com.uuorb.journal.model.ChecklistTemplate;
import com.uuorb.journal.model.ChecklistTemplateItem;
import com.uuorb.journal.model.ChecklistTrip;
import com.uuorb.journal.model.ChecklistTripItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ChecklistService {

    private static final DateTimeFormatter DISPLAY_TIME =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ChecklistTripMapper tripMapper;
    private final ChecklistItemMapper itemMapper;
    private final ChecklistTripItemMapper tripItemMapper;
    private final ChecklistTemplateMapper templateMapper;
    private final ChecklistTemplateItemMapper templateItemMapper;

    public ChecklistService(
        ChecklistTripMapper tripMapper,
        ChecklistItemMapper itemMapper,
        ChecklistTripItemMapper tripItemMapper,
        ChecklistTemplateMapper templateMapper,
        ChecklistTemplateItemMapper templateItemMapper
    ) {
        this.tripMapper = tripMapper;
        this.itemMapper = itemMapper;
        this.tripItemMapper = tripItemMapper;
        this.templateMapper = templateMapper;
        this.templateItemMapper = templateItemMapper;
    }

    public List<TripChecklistVO> listTrips(String userId) {
        return tripMapper.selectByUserId(userId).stream()
            .filter(item -> item.getDeletedAt() == null)
            .map(trip -> toTripVO(trip, tripItemMapper.selectByTripId(trip.getId())))
            .toList();
    }

    public TripChecklistVO currentTrip(String userId) {
        ChecklistTrip trip = tripMapper.selectCurrentByUserId(userId);
        return trip == null ? null : toTripVO(trip, tripItemMapper.selectByTripId(trip.getId()));
    }

    public TripChecklistVO getTrip(String userId, Integer tripId) throws CustomException {
        ChecklistTrip trip = requireTrip(userId, tripId);
        return toTripVO(trip, tripItemMapper.selectByTripId(trip.getId()));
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
        return toTripVO(trip, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    public TripChecklistVO updateTrip(String userId, TripChecklistVO request) throws CustomException {
        if (request == null || request.getId() == null || request.getId() <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        ChecklistTrip trip = tripMapper.selectByIdAndUserIdForUpdate(request.getId(), userId);
        if (trip == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        String name = required(request.getName(), 128);
        tripMapper.updateNameByIdAndUserId(trip.getId(), userId, name);
        reconcileTripItems(userId, trip.getId(), request.getItemList());

        ChecklistTrip updated = requireTrip(userId, trip.getId());
        return toTripVO(updated, tripItemMapper.selectByTripId(updated.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public TripChecklistItemVO toggleTripItem(
        String userId,
        Integer tripItemId,
        Boolean isPacked
    ) throws CustomException {
        if (tripItemId == null || tripItemId <= 0 || isPacked == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        if (tripItemMapper.togglePackedByIdAndUserId(tripItemId, userId, isPacked) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        ChecklistTripItem item = tripItemMapper.selectByIdAndUserId(tripItemId, userId);
        if (item == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return toTripItemVO(item);
    }

    @Transactional(rollbackFor = Exception.class)
    public TripChecklistVO switchCurrentTrip(String userId, Integer tripId) throws CustomException {
        Integer userIdRow = tripMapper.lockUserRow(userId);
        if (userIdRow == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        ChecklistTrip target = tripMapper.selectByIdAndUserIdForUpdate(tripId, userId);
        if (target == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        tripMapper.clearCurrentByUserId(userId);
        tripMapper.setCurrentByIdAndUserId(tripId, userId);
        ChecklistTrip updated = requireTrip(userId, tripId);
        return toTripVO(updated, tripItemMapper.selectByTripId(tripId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTrip(String userId, Integer tripId) throws CustomException {
        if (tripId == null || tripId <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        Integer userIdRow = tripMapper.lockUserRow(userId);
        if (userIdRow == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        ChecklistTrip target = tripMapper.selectByIdAndUserIdForUpdate(tripId, userId);
        if (target == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        boolean wasCurrent = Boolean.TRUE.equals(target.getCurrent());
        tripItemMapper.softDeleteByTripIdAndUserId(tripId, userId);
        if (tripMapper.softDeleteByIdAndUserId(tripId, userId) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        if (wasCurrent) {
            List<ChecklistTrip> remaining = tripMapper.selectByUserId(userId);
            if (!remaining.isEmpty()) {
                tripMapper.setCurrentByIdAndUserId(remaining.get(0).getId(), userId);
            }
        }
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

    public List<ChecklistTemplateVO> listTemplates(String userId) {
        return templateMapper.selectByUserId(userId).stream()
            .filter(template -> template.getDeletedAt() == null)
            .map(this::toTemplateVO)
            .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistTemplateVO createTemplate(
        String userId,
        ChecklistTemplateVO request
    ) throws CustomException {
        ChecklistTemplate template = toTemplateEntity(userId, request);
        templateMapper.insert(template);
        reconcileTemplateItems(userId, template.getId(), request.getItemList());
        return toTemplateVO(requireTemplate(userId, template.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistTemplateVO updateTemplate(
        String userId,
        ChecklistTemplateVO request
    ) throws CustomException {
        if (request == null || request.getId() == null || request.getId() <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        ChecklistTemplate existing =
            templateMapper.selectByIdAndUserIdForUpdate(request.getId(), userId);
        if (existing == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        ChecklistTemplate template = toTemplateEntity(userId, request);
        template.setId(existing.getId());
        if (templateMapper.updateInfoByIdAndUserId(template) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        reconcileTemplateItems(userId, existing.getId(), request.getItemList());
        return toTemplateVO(requireTemplate(userId, existing.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTemplate(String userId, Integer templateId) throws CustomException {
        ChecklistTemplate template =
            templateMapper.selectByIdAndUserIdForUpdate(templateId, userId);
        if (template == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        templateItemMapper.softDeleteByTemplateIdAndUserId(templateId, userId);
        if (templateMapper.softDeleteByIdAndUserId(templateId, userId) == 0) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public ChecklistTemplateVO copyTemplate(
        String userId,
        Integer sourceTemplateId,
        String newName
    ) throws CustomException {
        ChecklistTemplate source =
            templateMapper.selectByIdAndUserIdForUpdate(sourceTemplateId, userId);
        if (source == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        ChecklistTemplate copy = ChecklistTemplate.builder()
            .userId(userId)
            .name(required(newName, 128))
            .description(source.getDescription())
            .category(source.getCategory())
            .build();
        templateMapper.insert(copy);

        for (ChecklistTemplateItem sourceItem :
            templateItemMapper.selectByTemplateId(sourceTemplateId)) {
            templateItemMapper.insert(ChecklistTemplateItem.builder()
                .templateId(copy.getId())
                .itemId(sourceItem.getItemId())
                .itemName(sourceItem.getItemName())
                .category(sourceItem.getCategory())
                .img(sourceItem.getImg())
                .quantity(sourceItem.getQuantity())
                .indexOrder(sourceItem.getIndexOrder())
                .build());
        }
        return toTemplateVO(requireTemplate(userId, copy.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public TripChecklistVO instantiateTemplate(
        String userId,
        TemplateInstantiateVO request
    ) throws CustomException {
        if (request == null || request.getSourceTemplateId() == null
            || request.getSourceTemplateId() <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        String name = required(request.getName(), 128);
        ChecklistTemplate source =
            templateMapper.selectByIdAndUserIdForUpdate(request.getSourceTemplateId(), userId);
        if (source == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        Integer userIdRow = tripMapper.lockUserRow(userId);
        if (userIdRow == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }

        ChecklistTrip trip = ChecklistTrip.builder()
            .userId(userId)
            .name(name)
            .current(tripMapper.countActiveByUserId(userId) == 0)
            .build();
        tripMapper.insert(trip);

        List<ChecklistTemplateItem> sourceItems =
            templateItemMapper.selectByTemplateId(source.getId());
        for (ChecklistTemplateItem sourceItem : sourceItems) {
            tripItemMapper.insert(ChecklistTripItem.builder()
                .tripId(trip.getId())
                .itemName(sourceItem.getItemName())
                .quantity(sourceItem.getQuantity())
                .packed(false)
                .indexOrder(sourceItem.getIndexOrder())
                .build());
        }
        return toTripVO(trip, tripItemMapper.selectByTripId(trip.getId()));
    }

    private void reconcileTripItems(
        String userId,
        Integer tripId,
        List<TripChecklistItemVO> requestedItems
    ) throws CustomException {
        List<ChecklistTripItem> existing = tripItemMapper.selectByTripIdForUpdate(tripId);
        Map<Integer, ChecklistTripItem> existingById = new HashMap<>();
        for (ChecklistTripItem item : existing) {
            existingById.put(item.getId(), item);
        }

        List<TripChecklistItemVO> items =
            requestedItems == null ? List.of() : requestedItems;
        Set<Integer> seenIds = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        List<Integer> keepIds = new ArrayList<>();
        int indexOrder = 0;

        for (TripChecklistItemVO request : items) {
            if (request == null) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            String itemName = required(request.getItemName(), 128);
            if (!seenNames.add(itemName)) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            Integer quantity = request.getQuantity() == null ? 1 : request.getQuantity();
            if (quantity < 1 || quantity > 999) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }

            Integer id = request.getId();
            if (id != null && id > 0) {
                if (!seenIds.add(id)) {
                    throw new CustomException(ResultStatus.PARAM_VALID);
                }
                if (!existingById.containsKey(id)) {
                    throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
                }
                ChecklistTripItem item = existingById.get(id);
                item.setItemName(itemName);
                item.setQuantity(quantity);
                item.setPacked(Boolean.TRUE.equals(request.getIsPacked()));
                item.setIndexOrder(indexOrder++);
                if (tripItemMapper.updateByIdAndUserId(item, userId) == 0) {
                    throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
                }
                keepIds.add(id);
            } else {
                ChecklistTripItem inserted = ChecklistTripItem.builder()
                    .tripId(tripId)
                    .itemName(itemName)
                    .quantity(quantity)
                    .packed(Boolean.TRUE.equals(request.getIsPacked()))
                    .indexOrder(indexOrder++)
                    .build();
                tripItemMapper.insert(inserted);
                keepIds.add(inserted.getId());
            }
        }
        tripItemMapper.softDeleteMissing(tripId, userId, keepIds);
    }

    private void reconcileTemplateItems(
        String userId,
        Integer templateId,
        List<ChecklistTemplateItemVO> requestedItems
    ) throws CustomException {
        List<ChecklistTemplateItem> existing =
            templateItemMapper.selectByTemplateIdForUpdate(templateId);
        Map<Integer, ChecklistTemplateItem> existingById = new HashMap<>();
        for (ChecklistTemplateItem item : existing) {
            existingById.put(item.getId(), item);
        }

        List<ChecklistTemplateItemVO> items =
            requestedItems == null ? List.of() : requestedItems;
        Set<Integer> seenIds = new HashSet<>();
        Set<String> seenNames = new HashSet<>();
        List<Integer> keepIds = new ArrayList<>();
        int indexOrder = 0;

        for (ChecklistTemplateItemVO request : items) {
            if (request == null) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            String itemName = required(request.getItemName(), 128);
            if (!seenNames.add(itemName)) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }
            Integer quantity = request.getQuantity() == null ? 1 : request.getQuantity();
            if (quantity < 1 || quantity > 999) {
                throw new CustomException(ResultStatus.PARAM_VALID);
            }

            Integer sourceItemId = request.getItemId();
            if (sourceItemId != null && sourceItemId <= 0) {
                sourceItemId = null;
            }
            ChecklistItem source = null;
            if (sourceItemId != null && sourceItemId > 0) {
                source = itemMapper.selectByIdAndUserId(sourceItemId, userId);
                if (source == null) {
                    throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
                }
            }
            String snapshotName = source == null ? itemName : source.getName();
            String snapshotCategory = source == null
                ? defaultCategory(request.getCategory())
                : Objects.toString(source.getCategory(), "其它");
            String snapshotImg = source == null ? optional(request.getImg(), 1024) : source.getImg();

            Integer id = request.getId();
            if (id != null && id > 0) {
                if (!seenIds.add(id)) {
                    throw new CustomException(ResultStatus.PARAM_VALID);
                }
                if (!existingById.containsKey(id)) {
                    throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
                }
                ChecklistTemplateItem item = existingById.get(id);
                item.setItemId(sourceItemId);
                item.setItemName(snapshotName);
                item.setCategory(snapshotCategory);
                item.setImg(snapshotImg);
                item.setQuantity(quantity);
                item.setIndexOrder(indexOrder++);
                if (templateItemMapper.updateByIdAndUserId(item, userId) == 0) {
                    throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
                }
                keepIds.add(id);
            } else {
                ChecklistTemplateItem inserted = ChecklistTemplateItem.builder()
                    .templateId(templateId)
                    .itemId(sourceItemId)
                    .itemName(snapshotName)
                    .category(snapshotCategory)
                    .img(snapshotImg)
                    .quantity(quantity)
                    .indexOrder(indexOrder++)
                    .build();
                templateItemMapper.insert(inserted);
                keepIds.add(inserted.getId());
            }
        }
        templateItemMapper.softDeleteMissing(templateId, userId, keepIds);
    }

    private ChecklistTrip requireTrip(String userId, Integer tripId) throws CustomException {
        if (tripId == null || tripId <= 0) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        ChecklistTrip trip = tripMapper.selectByIdAndUserId(tripId, userId);
        if (trip == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return trip;
    }

    private ChecklistTemplate requireTemplate(
        String userId,
        Integer templateId
    ) throws CustomException {
        ChecklistTemplate template = templateMapper.selectByIdAndUserId(templateId, userId);
        if (template == null) {
            throw new CustomException(ResultStatus.NOT_OWN_RESOURCE);
        }
        return template;
    }

    private ChecklistItem toItemEntity(String userId, ChecklistItemVO request) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return ChecklistItem.builder()
            .userId(userId)
            .name(required(request.getName(), 128))
            .category(defaultCategory(request.getCategory()))
            .icon(optional(request.getIcon(), 64))
            .img(optional(request.getImg(), 1024))
            .build();
    }

    private ChecklistTemplate toTemplateEntity(
        String userId,
        ChecklistTemplateVO request
    ) throws CustomException {
        if (request == null) {
            throw new CustomException(ResultStatus.PARAM_VALID);
        }
        return ChecklistTemplate.builder()
            .userId(userId)
            .name(required(request.getName(), 128))
            .description(optional(request.getDescription(), 512))
            .category(defaultCategory(request.getCategory()))
            .build();
    }

    private TripChecklistVO toTripVO(
        ChecklistTrip trip,
        List<ChecklistTripItem> items
    ) {
        List<TripChecklistItemVO> itemList = items.stream()
            .filter(item -> item.getDeletedAt() == null)
            .map(this::toTripItemVO)
            .toList();
        return TripChecklistVO.builder()
            .id(trip.getId())
            .name(trip.getName())
            .current(Boolean.TRUE.equals(trip.getCurrent()))
            .itemList(itemList)
            .build();
    }

    private ChecklistTemplateVO toTemplateVO(ChecklistTemplate template) {
        List<ChecklistTemplateItemVO> itemList =
            templateItemMapper.selectByTemplateId(template.getId()).stream()
                .filter(item -> item.getDeletedAt() == null)
                .map(this::toTemplateItemVO)
                .toList();
        return ChecklistTemplateVO.builder()
            .id(template.getId())
            .userId(template.getUserId())
            .name(template.getName())
            .description(template.getDescription())
            .category(template.getCategory())
            .createTime(formatTime(template.getCreateTime()))
            .itemCount(itemList.size())
            .itemList(itemList)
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

    private TripChecklistItemVO toTripItemVO(ChecklistTripItem item) {
        return TripChecklistItemVO.builder()
            .id(item.getId())
            .tripId(item.getTripId())
            .itemName(item.getItemName())
            .isPacked(Boolean.TRUE.equals(item.getPacked()))
            .quantity(item.getQuantity())
            .build();
    }

    private ChecklistTemplateItemVO toTemplateItemVO(ChecklistTemplateItem item) {
        return ChecklistTemplateItemVO.builder()
            .id(item.getId())
            .templateId(item.getTemplateId())
            .itemId(item.getItemId())
            .quantity(item.getQuantity())
            .category(item.getCategory())
            .itemName(item.getItemName())
            .img(item.getImg())
            .build();
    }

    private String defaultCategory(String value) throws CustomException {
        String category = optional(value, 64);
        return category == null ? "其它" : category;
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
