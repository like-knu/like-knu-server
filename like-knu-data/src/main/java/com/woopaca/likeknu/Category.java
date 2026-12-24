package com.woopaca.likeknu;

import lombok.Getter;

import java.util.Arrays;

@Getter
public enum Category {

    STUDENT_NEWS("학생소식", "student-news"),
    LIBRARY("도서관", "library"),
    DORMITORY("생활관", "dormitory"),
    RECRUITMENT("채용소식", "recruitment-news"),
    DEPARTMENT("학과 공지", "department");

    private final String categoryName;
    private final String pathVariable;

    Category(String categoryName, String pathVariable) {
        this.categoryName = categoryName;
        this.pathVariable = pathVariable;
    }

    public static Category of(String category) {
        return Arrays.stream(Category.values())
                .filter(it -> it.pathVariable.equals(category))
                .findFirst()
                .orElseThrow();
    }
}
