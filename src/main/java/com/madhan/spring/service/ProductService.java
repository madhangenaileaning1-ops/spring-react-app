package com.madhan.spring.service;

import com.madhan.spring.model.Product;
import com.madhan.spring.repository.ProductRepo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProductService {
    @Autowired
    ProductRepo rpa;
//    List<Product> ProductArray = new ArrayList<>();
//
//    {
//        ProductArray.add(new Product("brush", 1001, 45));
//        ProductArray.add(new Product("paste", 1002, 80));
//    }

public List<Product> GetProductList(){
    return rpa.findAll();
}
public Product getProductByID( int prodID){
    return rpa.findById(prodID).orElse(new Product());

}
public String addProduct(Product prod){
    rpa.save(prod);
    return "Product "+prod.getProductID()+" added successfully.....";
}
public String updateProduct(Product prod){
    rpa.save(prod);
        return  "Product "+prod.getProductID()+" updated successfully.....";
}
public String deleteProduct(int prodID){
        rpa.deleteById(prodID);
        return "Product "+prodID+" deleted successfully.....";
}

    public List<Product> searchProduct(String searchTerm) {
    return rpa.searchProduct(searchTerm);
    }
}
