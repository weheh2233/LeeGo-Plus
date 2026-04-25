package com.leego.config;

import cn.hutool.crypto.SecureUtil;
import jakarta.annotation.PostConstruct;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.RedisTemplate;

import java.nio.charset.Charset;
import java.util.List;

@Configuration
public class InitVectorDatabaseConfig {

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;


    @Value("classpath:RAG/goods.json")
    private Resource opsFile;


    @PostConstruct
    public void init() {
        //读文件
        TextReader textReader = new TextReader(opsFile);
        textReader.setCharset(Charset.defaultCharset());

        //文件转换为向量，并开启分词（将文件分成一页一页的数据方便读取）
        List<Document> list= new TokenTextSplitter().transform(textReader.read());

        String sourceMetadata = (String)textReader.getCustomMetadata().get("source");
        String textHash = SecureUtil.md5(sourceMetadata); //hutool的加密工具，使用前观察有无hutool依赖
        String redisKey = "vector_xxx:" + textHash;

        //判断有没有存入,rediskey如果可以成功插入则表示以前没有加入过
        Boolean retFlag = redisTemplate.opsForValue().setIfAbsent(redisKey, "1");
        System.out.println("retFlag:" + retFlag);
        
        if(Boolean.TRUE.equals(retFlag)){
            //键不存在，可以加入向量数据库
            vectorStore.add(list);
            System.out.println("✅ 向量数据已成功存入 Redis Stack，文档数量: " + list.size());
        }else{
            //键存在，不加入向量数据库
            System.out.println("⚠️ 向量数据已存在，跳过插入");
        }
    }
}
