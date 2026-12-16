package com.campus.roombooking.controller;

import com.campus.roombooking.common.api.ApiResponse;
import com.campus.roombooking.common.context.UserContext;
import com.campus.roombooking.common.exception.BizException;
import com.campus.roombooking.dto.CheckinDTO;
import com.campus.roombooking.dto.FeedbackSubmitDTO;
import com.campus.roombooking.dto.IdentitySubmitDTO;
import com.campus.roombooking.dto.ReservationCreateDTO;
import com.campus.roombooking.dto.RoomBlockDTO;
import com.campus.roombooking.dto.RoomSaveDTO;
import com.campus.roombooking.service.CheckinService;
import com.campus.roombooking.service.DashboardService;
import com.campus.roombooking.service.FeedbackService;
import com.campus.roombooking.service.IdentityService;
import com.campus.roombooking.service.MeService;
import com.campus.roombooking.service.NotificationService;
import com.campus.roombooking.service.PunishmentService;
import com.campus.roombooking.service.ReservationService;
import com.campus.roombooking.service.RoomBlockService;
import com.campus.roombooking.service.RoomService;
import com.campus.roombooking.service.UserService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 兼容入口：{@code POST /api}，请求体 {@code {action, payload}}。
 *
 * <p>现有微信小程序是按 action 分发的，这里只做「action → service 方法」的翻译，
 * 不含任何业务判断，方便老前端零改动联调；新代码请直接使用 REST 接口。</p>
 *
 * <p>迁移完成后可以整类删除，不影响其它层。</p>
 */
@RestController
public class LegacyApiController {

    private final MeService meService;
    private final UserService userService;
    private final IdentityService identityService;
    private final RoomService roomService;
    private final RoomBlockService roomBlockService;
    private final ReservationService reservationService;
    private final NotificationService notificationService;
    private final FeedbackService feedbackService;
    private final DashboardService dashboardService;
    private final PunishmentService punishmentService;
    private final CheckinService checkinService;

    public LegacyApiController(MeService meService,
                               UserService userService,
                               IdentityService identityService,
                               RoomService roomService,
                               RoomBlockService roomBlockService,
                               ReservationService reservationService,
                               NotificationService notificationService,
                               FeedbackService feedbackService,
                               DashboardService dashboardService,
                               PunishmentService punishmentService,
                               CheckinService checkinService) {
        this.meService = meService;
        this.userService = userService;
        this.identityService = identityService;
        this.roomService = roomService;
        this.roomBlockService = roomBlockService;
        this.reservationService = reservationService;
        this.notificationService = notificationService;
        this.feedbackService = feedbackService;
        this.dashboardService = dashboardService;
        this.punishmentService = punishmentService;
        this.checkinService = checkinService;
    }

    /**
     * 按 action 分发到对应业务方法，响应结构与旧版一致：{@code {ok,data}} 或 {@code {ok:false,error}}。
     */
    @PostMapping("/api")
    public ApiResponse<Object> dispatch(@RequestBody Map<String, Object> body) {
        String action = str(body.get("action"));
        if (action == null || action.isBlank()) {
            throw BizException.validation("缺少有效操作名");
        }
        Object raw = body.get("payload");
        Map<String, Object> payload = raw instanceof Map<?, ?> map
                ? map.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                        entry -> String.valueOf(entry.getKey()), Map.Entry::getValue))
                : Map.of();
        String userId = UserContext.requireUserId();
        return ApiResponse.ok(route(action, payload, userId));
    }

    private Object route(String action, Map<String, Object> p, String userId) {
        return switch (action) {
            case "me" -> meService.me(userId);
            case "profile.updateAvatar" -> userService.updateAvatar(userId, str(p.get("avatarUrl")));

            case "identity.submit" -> identityService.submit(userId, identityDTO(p));

            case "rooms.list" -> roomService.listForDate(userId, str(p.get("date")));
            case "rooms.detail" -> roomService.detailForDate(userId, str(p.get("roomId")), str(p.get("date")));

            case "reservation.create" -> reservationService.create(userId, reservationDTO(p));
            case "reservation.mine" -> reservationService.mine(userId, str(p.get("status")), str(p.get("date")));
            case "reservation.detail" -> reservationService.detail(userId, str(p.get("id")));
            case "reservation.cancel" -> reservationService.cancel(userId, str(p.get("id")));
            case "reservation.supplement" -> reservationService.supplement(userId, str(p.get("id")), str(p.get("purpose")));
            case "reservation.checkin" -> checkinService.checkin(userId, str(p.get("id")), checkinDTO(p));
            case "reservation.checkinPhoto" ->
                    Map.of("photo", checkinService.photo(userId, str(p.get("id"))));

            case "notification.mine" -> notificationService.mine(userId);
            case "notification.read" -> notificationService.read(userId, str(p.get("id")));
            case "notification.readReservation" -> Map.of("readCount",
                    notificationService.readByReservation(userId, str(p.get("id"))));

            case "feedback.mine" -> feedbackService.mine(userId);
            case "feedback.submit" -> feedbackService.submit(userId, feedbackDTO(p));
            case "admin.feedback" -> feedbackService.adminList(userId, str(p.get("status")));
            case "admin.replyFeedback" -> feedbackService.reply(userId, str(p.get("id")), str(p.get("reply")));

            case "admin.dashboard" -> dashboardService.stats(userId);
            case "admin.rooms" -> roomService.adminRooms(userId);
            case "admin.roomCreate" -> roomService.create(userId, roomDTO(p));
            case "admin.roomUpdate" -> roomService.update(userId, str(p.get("roomId")), roomDTO(p));
            case "admin.roomDelete" -> {
                String roomId = str(p.get("roomId"));
                roomService.delete(userId, roomId);
                yield Map.of("id", roomId, "deleted", true);
            }
            case "admin.roomBlockPreview" -> roomBlockService.preview(userId, blockDTO(p));
            case "admin.roomBlockCreate" -> roomBlockService.create(userId, blockDTO(p));
            case "admin.roomBlockRelease" -> roomBlockService.release(userId, str(p.get("id")), str(p.get("reason")));

            case "admin.reservations" -> reservationService.adminList(userId, str(p.get("roomId")),
                    str(p.get("date")), str(p.get("status")), str(p.get("applicant")));
            case "admin.reservationDetail" -> reservationService.adminDetail(userId, str(p.get("id")));
            case "admin.reviewReservation" -> {
                com.campus.roombooking.dto.ReviewDTO review = new com.campus.roombooking.dto.ReviewDTO();
                review.setDecision(str(p.get("decision")));
                review.setAction(str(p.get("action")));
                review.setRoomId(str(p.get("roomId")));
                review.setReason(str(p.get("reason")));
                yield reservationService.review(userId, str(p.get("id")), review);
            }
            case "admin.cancelReservation" -> reservationService.adminCancel(userId, str(p.get("id")), str(p.get("reason")));

            case "admin.identities" -> identityService.list(userId, str(p.get("status")));
            case "admin.reviewIdentity" -> identityService.review(userId, str(p.get("id")),
                    str(p.get("decision")), str(p.get("reason")));

            case "admin.users" -> userService.adminUserList(userId, str(p.get("keyword")));
            case "admin.punish" -> punishmentService.punish(userId, str(p.get("userId")),
                    integer(p.get("days")), str(p.get("reason")));
            case "admin.unpunish" -> punishmentService.release(userId, str(p.get("id")), str(p.get("reason")));

            default -> throw BizException.notFound("接口不存在");
        };
    }

    /* ---------------- payload → DTO ---------------- */

    private IdentitySubmitDTO identityDTO(Map<String, Object> p) {
        IdentitySubmitDTO request = new IdentitySubmitDTO();
        request.setName(str(p.get("name")));
        request.setStudentNo(str(p.get("studentNo")));
        request.setIdentityType(str(p.get("identityType")));
        request.setPhone(str(p.get("phone")));
        return request;
    }

    private ReservationCreateDTO reservationDTO(Map<String, Object> p) {
        ReservationCreateDTO request = new ReservationCreateDTO();
        request.setRoomId(str(p.get("roomId")));
        request.setDate(str(p.get("date")));
        request.setStart(str(p.get("start")));
        request.setEnd(str(p.get("end")));
        request.setResponsibleTeacher(str(p.get("responsibleTeacher")));
        request.setBorrowerName(str(p.get("borrowerName")));
        request.setPurpose(str(p.get("purpose")));
        request.setAttendees(integer(p.get("attendees")));
        request.setPhone(str(p.get("phone")));
        request.setNotes(str(p.get("notes")));
        request.setRequestId(str(p.get("requestId")));
        Object acceptSwap = p.get("acceptSwap");
        request.setAcceptSwap(acceptSwap instanceof Boolean b ? b : "true".equalsIgnoreCase(str(acceptSwap)));
        return request;
    }

    private FeedbackSubmitDTO feedbackDTO(Map<String, Object> p) {
        FeedbackSubmitDTO request = new FeedbackSubmitDTO();
        request.setCategory(str(p.get("category")));
        request.setContent(str(p.get("content")));
        request.setRequestId(str(p.get("requestId")));
        return request;
    }

    private RoomSaveDTO roomDTO(Map<String, Object> p) {
        RoomSaveDTO request = new RoomSaveDTO();
        request.setId(str(p.get("id")));
        request.setNumber(str(p.get("number")));
        request.setCapacity(integer(p.get("capacity")));
        request.setLocation(str(p.get("location")));
        request.setEquipment(str(p.get("equipment")));
        request.setOpen(str(p.get("open")));
        request.setPhoto(str(p.get("photo")));
        request.setPhotoNote(str(p.get("photoNote")));
        return request;
    }

    private RoomBlockDTO blockDTO(Map<String, Object> p) {
        RoomBlockDTO request = new RoomBlockDTO();
        request.setRoomId(str(p.get("roomId")));
        request.setStartDate(str(p.get("startDate")));
        request.setEndDate(str(p.get("endDate")));
        request.setStart(str(p.get("start")));
        request.setEnd(str(p.get("end")));
        request.setReason(str(p.get("reason")));
        request.setPreviewVersion(str(p.get("previewVersion")));
        request.setRequestId(str(p.get("requestId")));
        return request;
    }

    private CheckinDTO checkinDTO(Map<String, Object> p) {
        CheckinDTO request = new CheckinDTO();
        request.setPhoto(str(p.get("photo")));
        request.setLatitude(decimal(p.get("latitude")));
        request.setLongitude(decimal(p.get("longitude")));
        return request;
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Double decimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw BizException.validation("参数格式不正确");
        }
    }

    private Integer integer(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw BizException.validation("参数格式不正确");
        }
    }
}
