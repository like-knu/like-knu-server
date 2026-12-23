package com.woopaca.likeknu;

/**
 * 학사일정 알림을 보내는 시점. 앞의 셋은 일정의 시작일, LAST_DAY는 종료일이 기준이다.
 */
public enum ScheduleAlarmTiming {

    THREE_DAYS_BEFORE,
    DAY_BEFORE,
    START_DAY,
    LAST_DAY
}
