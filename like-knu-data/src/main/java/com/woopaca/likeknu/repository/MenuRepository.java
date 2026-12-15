package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Cafeteria;
import com.woopaca.likeknu.entity.Menu;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface MenuRepository extends JpaRepository<Menu, String> {

    List<Menu> findByCafeteriaAndMenuDate(Cafeteria cafeteria, LocalDate menuDate);

    List<Menu> findByCafeteriaInAndMenuDateBetween(Collection<Cafeteria> cafeterias, LocalDate startDate, LocalDate endDate);
}
