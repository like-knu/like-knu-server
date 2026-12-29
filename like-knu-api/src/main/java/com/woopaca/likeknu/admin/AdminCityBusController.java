package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.admin.AdminCityBusService.Preview;
import com.woopaca.likeknu.admin.AdminCityBusService.Row;
import com.woopaca.likeknu.admin.AdminCityBusService.TimetableForm;
import com.woopaca.likeknu.admin.AdminCityBusService.UndoPreview;
import com.woopaca.likeknu.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.stream.IntStream;

@RequestMapping("/admin/city-buses")
@Controller
@RequiredArgsConstructor
public class AdminCityBusController {

    private final AdminUnhandledCounter unhandledCounter;
    private final AdminCityBusService cityBusService;

    @GetMapping
    public String cityBuses(Model model) {
        model.addAttribute("groups", cityBusService.findRoutes());
        return show("admin/city-buses", model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") String id, Model model) {
        return form(id, cityBusService.getForm(id), model);
    }

    /** @param params 시간에 쉼표가 있어도 나뉘지 않도록 변환하지 않고 받는다. */
    @PostMapping("/{id}")
    public String update(@PathVariable("id") String id, @RequestParam("step") Step step,
                         @RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        TimetableForm form = cityBusService.validate(id, toForm(params));
        if (step == Step.EDIT || form.hasError()) {
            return form(id, form, model);
        }
        if (step == Step.CHECK) {
            return confirm(id, cityBusService.preview(id, form), form, model);
        }
        cityBusService.update(id, form);
        redirect.addFlashAttribute("notice", cityBusService.getRoute(id).name() + " 시간표를 저장했어요. 앱에 바로 보여요.");
        return "redirect:/admin/city-buses";
    }

    @GetMapping("/{id}/undo")
    public String confirmUndo(@PathVariable("id") String id, Model model) {
        UndoPreview undo = cityBusService.previewUndo(id);
        model.addAttribute("isUndo", true);
        return confirm(id, undo.preview(), new TimetableForm(List.of(), undo.snapshot()), model);
    }

    @PostMapping("/{id}/undo")
    public String undo(@PathVariable("id") String id, @RequestParam("snapshot") String snapshot,
                       RedirectAttributes redirect) {
        cityBusService.undo(id, snapshot);
        redirect.addFlashAttribute("notice", cityBusService.getRoute(id).name() + " 시간표를 이전으로 되돌렸어요.");
        return "redirect:/admin/city-buses";
    }

    private String form(String id, TimetableForm form, Model model) {
        model.addAttribute("route", cityBusService.getRoute(id));
        model.addAttribute("form", form);
        return show("admin/city-bus-form", model);
    }

    private String confirm(String id, Preview preview, TimetableForm form, Model model) {
        model.addAttribute("route", cityBusService.getRoute(id));
        model.addAttribute("preview", preview);
        model.addAttribute("form", form);
        return show("admin/city-bus-confirm", model);
    }

    private String show(String view, Model model) {
        model.addAttribute("counts", unhandledCounter.count());
        return view;
    }

    private static TimetableForm toForm(MultiValueMap<String, String> params) {
        List<String> numbers = params.getOrDefault("numbers", List.of());
        List<String> times = params.getOrDefault("times", List.of());
        String snapshot = params.getFirst("snapshot");
        if (numbers.size() != times.size() || snapshot == null) {
            throw new BusinessException("입력한 내용을 읽지 못했어요. 다시 시도해 주세요.");
        }
        return new TimetableForm(IntStream.range(0, numbers.size())
                .mapToObj(i -> new Row(numbers.get(i), times.get(i), null))
                .toList(), snapshot);
    }

    /** 입력, 바뀌는 내용 확인, 저장 중 다음에 할 일 */
    public enum Step {
        EDIT, CHECK, SAVE
    }
}
