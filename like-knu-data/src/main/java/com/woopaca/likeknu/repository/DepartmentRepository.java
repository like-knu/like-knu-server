package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Department;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    List<Department> findAllByOrderByDisplayOrderAscIdAsc();

    List<Department> findAllByCollectingTrueAndBoardUrlIsNotNullOrderByDisplayOrderAscIdAsc();
}
