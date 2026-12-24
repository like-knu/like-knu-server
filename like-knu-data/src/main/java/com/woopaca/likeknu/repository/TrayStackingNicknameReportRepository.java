package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrayStackingNicknameReportRepository extends JpaRepository<TrayStackingNicknameReport, Long> {

    boolean existsByDeviceIdAndNicknameAndReporterDeviceId(String deviceId, String nickname, String reporterDeviceId);

    int countByDeviceIdAndNickname(String deviceId, String nickname);
}
