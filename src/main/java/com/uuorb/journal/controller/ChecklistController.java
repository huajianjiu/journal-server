package com.uuorb.journal.controller;

import com.uuorb.journal.annotation.Authorization;
import com.uuorb.journal.annotation.UserId;
import com.uuorb.journal.constant.ResultStatus;
import com.uuorb.journal.controller.vo.ChecklistItemVO;
import com.uuorb.journal.controller.vo.Result;
import com.uuorb.journal.controller.vo.TripChecklistVO;
import com.uuorb.journal.exception.CustomException;
import com.uuorb.journal.service.ChecklistService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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
}
