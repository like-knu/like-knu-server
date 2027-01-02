package com.woopaca.likeknu.repository;

import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.Menu;
import com.woopaca.likeknu.entity.MenuRating;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MenuRatingRepository extends JpaRepository<MenuRating, Long> {

    @Query("""
            SELECT r.menu.id AS menuId, r.device.id AS deviceId, r.rating AS rating
            FROM MenuRating r
            WHERE r.menu.id IN :menuIds
            """)
    List<GivenRating> findGivenRatings(@Param("menuIds") Collection<String> menuIds);

    Optional<MenuRating> findByMenuAndDevice(Menu menu, Device device);

    interface GivenRating {

        String getMenuId();

        String getDeviceId();

        int getRating();
    }
}
