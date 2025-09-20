package com.madhan.spring.controller;

import com.madhan.spring.model.Product;
import com.madhan.spring.service.ProductService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@CrossOrigin(origins = "*")
@RequestMapping("/api")
public class ProjectController {
    @Autowired
    ProductService prj;
    @GetMapping("/products")

    public List<Product> getProducts(){
        return prj.GetProductList();
    }
    @CrossOrigin(origins = "http://localhost:5173")
    @GetMapping("/products/{prodID}")
    public Product getProductByID(@PathVariable int prodID){
        return prj.getProductByID(prodID);
    }
    @PostMapping(
            value = "/products",
            consumes = { MediaType.MULTIPART_FORM_DATA_VALUE }   // ✅ tell Spring you accept multipart
    )
    public String addProduct(
            @RequestParam("productName") String productName,
            @RequestParam("productCount") int productCount,
            @RequestParam("productImage") MultipartFile productImage) {

        Product prod = new Product();
        prod.setProductName(productName);
        prod.setProductCount(productCount);

        // Save file name or bytes in DB
        try {
            prod.setImageData(productImage.getBytes());   // if you store as BLOB
            // OR save productImage.getOriginalFilename() if you store path
        } catch (Exception e) {
            e.printStackTrace();
            return "Error uploading image!";
        }

        return prj.addProduct(prod);
    }
    @PutMapping("/products/{prodID}")
    public String updateProduct(@RequestBody Product Prod){
        return prj.updateProduct(Prod);
    }
    @DeleteMapping("/products/{prodID}")
    public String deleteProduct(@PathVariable int prodID){
        return prj.deleteProduct(prodID);
    }
    @GetMapping("/products/search")
    public List<Product> searchProduct(@RequestParam String value){
        return prj.searchProduct(value);
    }

}
