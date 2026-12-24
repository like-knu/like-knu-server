package com.woopaca.likeknu.job.announcement.department;

import java.util.List;

/**
 * 하루 동안 한 번도 수집하지 못한 학과가 있을 때 발행한다.
 */
public record DepartmentCollectFailedEvent(List<String> departmentNames) {
}
