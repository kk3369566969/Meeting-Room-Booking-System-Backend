package com.campus.roombooking.service.impl;

import com.campus.roombooking.vo.RoomBlockVO;
import com.campus.roombooking.entity.RoomBlock;
import com.campus.roombooking.service.RoomBlockVOAssembler;
import com.campus.roombooking.service.UserDirectoryService;
import org.springframework.stereotype.Service;

/**
 * 停用记录视图装配实现。
 */
@Service
public class RoomBlockVOAssemblerImpl implements RoomBlockVOAssembler {

    private final UserDirectoryService userDirectoryService;

    public RoomBlockVOAssemblerImpl(UserDirectoryService userDirectoryService) {
        this.userDirectoryService = userDirectoryService;
    }

    @Override
    public RoomBlockVO toVO(RoomBlock block, long now) {
        RoomBlockVO view = new RoomBlockVO();
        view.setId(block.getId());
        view.setRoomId(block.getRoomId());
        view.setStartDate(block.getStartDate() == null ? null : block.getStartDate().toString());
        view.setEndDate(block.getEndDate() == null ? null : block.getEndDate().toString());
        view.setStart(block.getStartTime());
        view.setEnd(block.getEndTime());
        view.setStartAt(block.getStartAt());
        view.setEndAt(block.getEndAt());
        view.setReason(block.getReason());
        view.setStatus(block.getStatus());
        view.setCreatedBy(block.getCreatedBy());
        view.setCreatedAt(block.getCreatedAt());
        view.setCancelledCount(block.getCancelledCount());
        view.setReleasedAt(block.getReleasedAt());
        view.setReleasedBy(block.getReleasedBy());
        view.setReleaseReason(block.getReleaseReason());

        view.setCreatedByName(userDirectoryService.nameOf(block.getCreatedBy()));
        view.setReleasedByName(block.getReleasedBy() == null ? "" : userDirectoryService.nameOf(block.getReleasedBy()));
        boolean live = "active".equals(block.getStatus()) && block.getEndAt() != null && block.getEndAt() > now;
        view.setCanRelease(live);
        view.setStatusText("released".equals(block.getStatus()) ? "已解除"
                : block.getEndAt() <= now ? "已结束"
                : block.getStartAt() > now ? "已安排" : "停用中");
        return view;
    }
}
