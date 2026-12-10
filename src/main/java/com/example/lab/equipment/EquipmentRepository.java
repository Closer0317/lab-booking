package com.example.lab.equipment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    Optional<Equipment> findByCode(String code);

    @Query("""
            select e from Equipment e
             where (:keyword is null or lower(e.name) like lower(concat('%', :keyword, '%'))
                    or lower(e.code) like lower(concat('%', :keyword, '%'))
                    or lower(e.category) like lower(concat('%', :keyword, '%')))
             order by e.id asc
            """)
    List<Equipment> search(String keyword);
}