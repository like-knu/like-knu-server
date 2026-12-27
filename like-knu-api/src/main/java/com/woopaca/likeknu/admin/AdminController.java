package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.ChatAnswerFilter;
import com.woopaca.likeknu.LoungeReportTargetType;
import com.woopaca.likeknu.admin.AdminBannerService.BannerForm;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.service.chat.ChatConversationService;
import com.woopaca.likeknu.service.chat.ChatRollout;
import com.woopaca.likeknu.service.chat.ChatService;
import com.woopaca.likeknu.service.chat.ChatUsageReport;
import com.woopaca.likeknu.service.traystacking.TrayStackingNicknameService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@RequestMapping("/admin")
@Controller
@RequiredArgsConstructor
public class AdminController {

    private static final int PAGE_SIZE = 20;

    private final AdminReportService reportService;
    private final AdminFeedbackService feedbackService;
    private final AdminBannerService bannerService;
    private final AdminVersionService versionService;
    private final TrayStackingNicknameService nicknameService;
    private final ChatService chatService;
    private final ChatRollout chatRollout;
    private final ChatUsageReport chatUsageReport;
    private final ChatConversationService conversationService;

    /** 메뉴와 홈에 보여줄, 처리하지 않은 개수 */
    @ModelAttribute
    public void addCounts(HttpServletRequest request, Model model) {
        if (request.getMethod().equals("GET")) {
            model.addAttribute("counts", new Counts(
                    reportService.countUnhandledLounge(), reportService.countUnhandledNicknames(),
                    feedbackService.countUnhandledDataReports(), feedbackService.countUnhandledChatReports(),
                    feedbackService.countUnhandledSuggestions()));
        }
    }

    @GetMapping
    public String home(Model model) {
        model.addAttribute("banners", bannerService.findShowing());
        model.addAttribute("version", versionService.findAll().stream().findFirst().orElse(null));
        return "admin/home";
    }

    @GetMapping("/reports")
    public String reports(@RequestParam(name = "type", defaultValue = "lounge") String type,
                          @RequestParam(name = "handled", defaultValue = "false") boolean handled,
                          @RequestParam(name = "page", defaultValue = "0") int page, Model model) {
        boolean isNickname = type.equals("nickname");
        model.addAttribute("type", isNickname ? "nickname" : "lounge");
        model.addAttribute("handled", handled);
        model.addAttribute("items", isNickname
                ? reportService.findNicknameReports(handled, pageOf(page))
                : reportService.findLoungeReports(handled, pageOf(page)));
        return "admin/reports";
    }

    @PostMapping("/reports/lounge/{targetType}/{targetId}")
    public String handleLoungeReport(@PathVariable("targetType") LoungeReportTargetType targetType,
                                     @PathVariable("targetId") Long targetId,
                                     @RequestParam("action") AdminReportService.Action action,
                                     @RequestParam(name = "handled", defaultValue = "false") boolean handled,
                                     RedirectAttributes redirect) {
        reportService.handleLounge(targetType, targetId, action);
        redirect.addFlashAttribute("notice", switch (action) {
            case HIDE -> "숨겼어요.";
            case KEEP -> "문제없음으로 처리했어요.";
            case DELETE -> "삭제했어요.";
        });
        return "redirect:/admin/reports?type=lounge&handled=" + handled;
    }

    @PostMapping("/reports/nickname/{reportId}/reset")
    public String resetNickname(@PathVariable("reportId") Long reportId, RedirectAttributes redirect) {
        nicknameService.resetByAdmin(reportId);
        redirect.addFlashAttribute("notice", "닉네임을 다시 쓰지 못하게 막았어요.");
        return "redirect:/admin/reports?type=nickname";
    }

    @PostMapping("/reports/nickname/{reportId}/dismiss")
    public String dismissNickname(@PathVariable("reportId") Long reportId, RedirectAttributes redirect) {
        nicknameService.dismissByAdmin(reportId);
        redirect.addFlashAttribute("notice", "신고를 처리했어요.");
        return "redirect:/admin/reports?type=nickname";
    }

    @GetMapping("/feedback")
    public String feedback(@RequestParam(name = "type", defaultValue = "data") String type,
                           @RequestParam(name = "handled", defaultValue = "false") boolean handled,
                           @RequestParam(name = "page", defaultValue = "0") int page, Model model) {
        model.addAttribute("handled", handled);
        switch (type) {
            case "suggestion" -> {
                model.addAttribute("type", type);
                model.addAttribute("items", feedbackService.findSuggestions(handled, pageOf(page)));
            }
            case "chat" -> {
                model.addAttribute("type", type);
                model.addAttribute("items", feedbackService.findChatReports(handled, pageOf(page)));
                model.addAttribute("summary", feedbackService.summarizeChatFeedback());
            }
            default -> {
                model.addAttribute("type", "data");
                model.addAttribute("items", feedbackService.findDataReports(handled, pageOf(page)));
            }
        }
        return "admin/feedback";
    }

    @PostMapping("/feedback/data/{id}")
    public String handleDataReport(@PathVariable("id") Long id, @RequestParam("handled") boolean handled,
                                   RedirectAttributes redirect) {
        feedbackService.changeDataReportHandled(id, handled);
        return redirectToFeedback("data", handled, redirect);
    }

    @PostMapping("/feedback/chat/{id}")
    public String handleChatReport(@PathVariable("id") Long id, @RequestParam("handled") boolean handled,
                                   RedirectAttributes redirect) {
        feedbackService.changeDataReportHandled(id, handled);
        return redirectToFeedback("chat", handled, redirect);
    }

    @PostMapping("/feedback/suggestion/{id}")
    public String handleSuggestion(@PathVariable("id") Long id, @RequestParam("handled") boolean handled,
                                   RedirectAttributes redirect) {
        feedbackService.changeSuggestionHandled(id, handled);
        return redirectToFeedback("suggestion", handled, redirect);
    }

    /** 처리하기 전에 보던 목록으로 돌아간다. */
    private static String redirectToFeedback(String type, boolean handled, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", handled ? "완료로 표시했어요." : "처리 전으로 되돌렸어요.");
        return "redirect:/admin/feedback?type=" + type + "&handled=" + !handled;
    }

    @GetMapping("/banners")
    public String banners(Model model) {
        model.addAttribute("banners", bannerService.findAll());
        return "admin/banners";
    }

    @GetMapping("/banners/new")
    public String newBanner(@RequestParam(name = "copy", required = false) Long copyId, Model model) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        BannerForm source = copyId == null ? null : bannerService.getForm(copyId);
        return bannerForm(null, new BannerForm(
                source == null ? "" : source.title(),
                source == null ? "" : source.body(),
                source == null ? "" : source.linkPath(),
                source == null ? "" : source.minAppVersion(),
                now, now.plusDays(7)), model);
    }

    @PostMapping("/banners")
    public String createBanner(BannerForm form, Model model, RedirectAttributes redirect) {
        try {
            bannerService.create(form);
        } catch (BusinessException exception) {
            model.addAttribute("error", exception.getMessage());
            return bannerForm(null, form, model);
        }
        redirect.addFlashAttribute("notice", "배너를 등록했어요.");
        return "redirect:/admin/banners";
    }

    @GetMapping("/banners/{id}")
    public String editBanner(@PathVariable("id") Long id, Model model) {
        return bannerForm(id, bannerService.getForm(id), model);
    }

    @PostMapping("/banners/{id}")
    public String updateBanner(@PathVariable("id") Long id, BannerForm form, Model model, RedirectAttributes redirect) {
        try {
            bannerService.update(id, form);
        } catch (BusinessException exception) {
            model.addAttribute("error", exception.getMessage());
            return bannerForm(id, form, model);
        }
        redirect.addFlashAttribute("notice", "배너를 수정했어요.");
        return "redirect:/admin/banners";
    }

    @PostMapping("/banners/{id}/active")
    public String changeBannerActive(@PathVariable("id") Long id, @RequestParam("active") boolean active,
                                     RedirectAttributes redirect) {
        bannerService.changeActive(id, active);
        redirect.addFlashAttribute("notice", active ? "배너를 켰어요." : "배너를 껐어요.");
        return "redirect:/admin/banners";
    }

    private static String bannerForm(Long bannerId, BannerForm form, Model model) {
        model.addAttribute("bannerId", bannerId);
        model.addAttribute("form", form);
        return "admin/banner-form";
    }

    @GetMapping("/versions")
    public String versions(Model model) {
        model.addAttribute("versions", versionService.findAll());
        return "admin/versions";
    }

    @PostMapping("/versions")
    public String registerVersion(@RequestParam("version") String version, RedirectAttributes redirect) {
        versionService.register(version);
        redirect.addFlashAttribute("notice", version.strip() + " 버전을 등록했어요.");
        return "redirect:/admin/versions";
    }

    @PostMapping("/versions/{id}/cancel")
    public String cancelVersion(@PathVariable("id") Long id, RedirectAttributes redirect) {
        versionService.cancel(id);
        redirect.addFlashAttribute("notice", "등록을 취소했어요.");
        return "redirect:/admin/versions";
    }

    @GetMapping("/chat")
    public String chat(Model model) {
        model.addAttribute("isRunning", chatService.isRunning());
        model.addAttribute("percent", chatRollout.getPercent());
        model.addAttribute("openDevices", chatRollout.countOpenDevices());
        model.addAttribute("changes", chatRollout.findRecentChanges());
        model.addAttribute("report", chatUsageReport.create());
        return "admin/chat";
    }

    @GetMapping("/chat/answers")
    public String chatAnswers(@RequestParam(name = "filter", defaultValue = "ALL") ChatAnswerFilter filter,
                              @RequestParam(name = "reviewed", defaultValue = "false") boolean reviewed,
                              @RequestParam(name = "page", defaultValue = "0") int page, Model model) {
        model.addAttribute("filters", ChatAnswerFilter.values());
        model.addAttribute("filter", filter);
        model.addAttribute("reviewed", reviewed);
        model.addAttribute("items", conversationService.findReviews(filter, reviewed, pageOf(page)));
        return "admin/chat-answers";
    }

    /** 처리하기 전에 보던 목록으로 돌아간다. */
    @PostMapping("/chat/answers")
    public String reviewChatAnswers(@RequestParam("ids") List<Long> ids,
                                    @RequestParam(name = "seenBadIds", defaultValue = "") List<Long> seenBadIds,
                                    @RequestParam("reviewed") boolean reviewed,
                                    @RequestParam(name = "filter", defaultValue = "ALL") ChatAnswerFilter filter,
                                    RedirectAttributes redirect) {
        if (reviewed) {
            int count = conversationService.markReviewed(ids, seenBadIds);
            int skipped = ids.size() - count;
            redirect.addFlashAttribute("notice", "답변 " + count + "개를 확인했어요."
                    + (skipped > 0 ? " 그사이 바뀐 답변 " + skipped + "개는 표시하지 않았어요." : ""));
        } else {
            conversationService.cancelReviewed(ids);
            redirect.addFlashAttribute("notice", "확인 전으로 되돌렸어요.");
        }
        return "redirect:/admin/chat/answers?filter=" + filter + "&reviewed=" + !reviewed;
    }

    @PostMapping("/chat/percent")
    public String changeChatPercent(@RequestParam("percent") int percent, RedirectAttributes redirect) {
        chatRollout.changePercent(percent);
        redirect.addFlashAttribute("notice", "챗봇 공개 비율을 " + percent + "%로 바꿨어요.");
        return "redirect:/admin/chat";
    }

    private static Pageable pageOf(int page) {
        return PageRequest.of(Math.max(page, 0), PAGE_SIZE);
    }

    public record Counts(long lounge, long nickname, long dataReport, long chatReport, long suggestion) {

        public long reports() {
            return lounge + nickname;
        }

        public long feedback() {
            return dataReport + chatReport + suggestion;
        }
    }
}
