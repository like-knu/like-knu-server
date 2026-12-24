package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.entity.DataReport;
import com.woopaca.likeknu.entity.Suggestion;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DataReportRepository;
import com.woopaca.likeknu.repository.SuggestionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminFeedbackService {

    private final DataReportRepository dataReportRepository;
    private final SuggestionRepository suggestionRepository;

    public long countUnhandledDataReports() {
        return dataReportRepository.countByHandledFalse();
    }

    public long countUnhandledSuggestions() {
        return suggestionRepository.countByHandledFalse();
    }

    public Slice<DataReport> findDataReports(boolean handled, Pageable pageable) {
        return dataReportRepository.findAllByHandledOrderByIdDesc(handled, pageable);
    }

    public Slice<Suggestion> findSuggestions(boolean handled, Pageable pageable) {
        return suggestionRepository.findAllByHandledOrderByIdDesc(handled, pageable);
    }

    @Transactional
    public void changeDataReportHandled(Long id, boolean handled) {
        dataReportRepository.findById(id)
                .orElseThrow(() -> new BusinessException("제보를 찾을 수 없어요."))
                .changeHandled(handled);
    }

    @Transactional
    public void changeSuggestionHandled(Long id, boolean handled) {
        suggestionRepository.findById(id)
                .orElseThrow(() -> new BusinessException("건의를 찾을 수 없어요."))
                .changeHandled(handled);
    }
}
