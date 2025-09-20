package com.madhan.spring.controller;

import com.madhan.spring.service.VectorStoreService;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

@RestController
public class FileController {
    @RequestMapping("/file")
    public List<VectorStoreService.SearchResult> FileQuery() throws IOException, InterruptedException {
        String text = "go away com again another day";
        String qdrantUrl = "http://localhost:6333";
        String embedderUrl = "http://localhost:8081"; // FastAPI embed server from earlier
        VectorStoreService vs = new VectorStoreService(qdrantUrl, "docs", embedderUrl, 384);

        String docText = Files.readString(Paths.get("C:\\Users\\Lenovo\\Downloads\\10mb-examplefile-com.txt"), StandardCharsets.UTF_8);

        // store document
        vs.storeTextInVectorDatabase("doc-2025-08-17", docText);

        // query
        List<VectorStoreService.SearchResult> results = vs.queryDataFromVectorDatabase("how to brew tea", 5);
        results.forEach(System.out::println);

return results;
    }
}
