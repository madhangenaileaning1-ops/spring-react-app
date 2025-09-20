package com.madhan.spring.repository;

import com.madhan.spring.model.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductRepo extends JpaRepository<Product,Integer> {
    @Query("SELECT p from Product p WHERE "+
            "LOWER(p.productName) LIKE LOWER(CONCAT('%', :value , '%'))"
    )
List<Product> searchProduct(String value);
}
