package com.madhan.spring.model;

import jakarta.persistence.*;
import org.springframework.stereotype.Component;

@Entity
public class Product {

    private String productName;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)

    private int productID;

    public Product() {
    }
    private int productCount;

    public byte[] getImageData() {
        return imageData;
    }
    public void setImageData(byte[] imageData) {
        this.imageData = imageData;
    }

    @Lob
    private byte[] imageData;

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public void setProductID(int productID) {
        this.productID = productID;
    }

    public void setProductCount(int productCount) {
        this.productCount = productCount;
    }

    public String getProductName() {
        return productName;
    }

    public int getProductID() {
        return productID;
    }

    public int getProductCount() {
        return productCount;
    }

//    public Product(String productName, int productID, int productCount){
//        this.productName = productName;
//        this.productID = productID;
//        this.productCount = productCount;

    public Product(String productName, int productID, int productCount) {
        this.productName = productName;
        this.productID = productID;
        this.productCount = productCount;
    }
//    }

}
