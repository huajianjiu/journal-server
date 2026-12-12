package com.uuorb.journal.controller;

import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.ChecklistTemplateVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TemplateInstantiateVO;
import com.uuorb.journal.controller.vo.TripChecklistItemVO;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.service.ChecklistService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/checklist")
public class ChecklistController {

    private final ChecklistService service;

    public ChecklistController(ChecklistService service) {
        this.service = service;
    }

    @Authorization
    @GetMapping("/trip/list")
    Result<List<TripChecklistVO>> listTrips(@UserId String userId) {
        return Result.ok(service.listTrips(userId));
    }

    @Authorization
    @GetMapping("/trip/detail/current")
    Result<TripChecklistVO> currentTrip(@UserId String userId) {
        return Result.ok(service.currentTrip(userId));
    }

    @Authorization
    @GetMapping("/trip/detail/{tripId}")
    Result<TripChecklistVO> tripDetail(
        @UserId String userId,
        @PathVariable("tripId") Integer tripId
    ) throws CustomException {
        if (tripId == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.getTrip(userId, tripId));
    }

    @Authorization
    @PostMapping("/trip/create")
    Result<TripChecklistVO> createTrip(
        @UserId String userId,
        @RequestBody(required = false) TripChecklistVO request
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.createTrip(userId, request));
    }

    @Authorization
    @PostMapping("/trip/update")
    Result<TripChecklistVO> updateTrip(
        @UserId String userId,
        @RequestBody(required = false) TripChecklistVO request
    ) throws CustomException {
        if (request == null || request.getId() == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.updateTrip(userId, request));
    }

    @Authorization
    @PostMapping("/trip/toggle")
    Result<TripChecklistItemVO> toggleTripItem(
        @UserId String userId,
        @RequestParam("tripItemId") Integer tripItemId,
        @RequestParam("isPacked") Boolean isPacked
    ) throws CustomException {
        return Result.ok(service.toggleTripItem(userId, tripItemId, isPacked));
    }

    @Authorization
    @PutMapping("/trip/toggle/{tripId}")
    Result<TripChecklistVO> switchCurrentTrip(
        @UserId String userId,
        @PathVariable("tripId") Integer tripId
    ) throws CustomException {
        return Result.ok(service.switchCurrentTrip(userId, tripId));
    }

    @Authorization
    @PostMapping("/trip/delete/{id}")
    Result<Void> deleteTrip(
        @UserId String userId,
        @PathVariable("id") Integer id
    ) throws CustomException {
        if (id == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        service.deleteTrip(userId, id);
        return Result.ok();
    }

    @Authorization
    @PostMapping("/trip/instantiate")
    Result<TripChecklistVO> instantiateTemplate(
        @UserId String userId,
        @RequestBody(required = false) TemplateInstantiateVO request
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.instantiateTemplate(userId, request));
    }

    @Authorization
    @GetMapping("/item/list/all")
    Result<List<ChecklistItemVO>> listItems(@UserId String userId) {
        return Result.ok(service.listItems(userId));
    }

    @Authorization
    @PostMapping("/item/add")
    Result<ChecklistItemVO> addItem(
        @UserId String userId,
        @RequestBody(required = false) ChecklistItemVO request
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.createItem(userId, request));
    }

    @Authorization
    @PostMapping("/item/update")
    Result<ChecklistItemVO> updateItem(
        @UserId String userId,
        @RequestBody(required = false) ChecklistItemVO request
    ) throws CustomException {
        if (request == null || request.getId() == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.updateItem(userId, request));
    }

    @Authorization
    @PostMapping("/item/delete/{id}")
    Result<Void> deleteItem(
        @UserId String userId,
        @PathVariable("id") Integer id
    ) throws CustomException {
        if (id == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        service.deleteItem(userId, id);
        return Result.ok();
    }

    @Authorization
    @GetMapping("/template/list")
    Result<List<ChecklistTemplateVO>> listTemplates(@UserId String userId) {
        return Result.ok(service.listTemplates(userId));
    }

    @Authorization
    @PostMapping("/template/create")
    Result<ChecklistTemplateVO> createTemplate(
        @UserId String userId,
        @RequestBody(required = false) ChecklistTemplateVO request
    ) throws CustomException {
        if (request == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.createTemplate(userId, request));
    }

    @Authorization
    @PostMapping("/template/update")
    Result<ChecklistTemplateVO> updateTemplate(
        @UserId String userId,
        @RequestBody(required = false) ChecklistTemplateVO request
    ) throws CustomException {
        if (request == null || request.getId() == null) {
            return Result.error(ResultStatus.PARAM_VALID);
        }
        return Result.ok(service.updateTemplate(userId, request));
    }

    @Authorization
    @PostMapping("/template/delete/{id}")
    Result<Void> deleteTemplate(
        @UserId String userId,
        @PathVariable("id") Integer id
    ) throws CustomException {
        service.deleteTemplate(userId, id);
        return Result.ok();
    }

    @Authorization
    @PostMapping("/template/copy/{id}")
    Result<ChecklistTemplateVO> copyTemplate(
        @UserId String userId,
        @PathVariable("id") Integer id,
        @RequestBody(required = false) Map<String, String> request
    ) throws CustomException {
        String newName = request == null ? null : request.get("newTemplateName");
        return Result.ok(service.copyTemplate(userId, id, newName));
    }
}
