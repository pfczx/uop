package com.platform.uop.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.platform.uop.collector.model.CollectorDefinition;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CollectorRegistryService {
    
    private final Map<String, CollectorDefinition> registry = new LinkedHashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    @PostConstruct
    void init() {
        try {
            // Load all *.json from classpath:collectors-registry/
            ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath:collectors-registry/*.json");
            
            for (Resource r : resources) {
                CollectorDefinition def = objectMapper.readValue(r.getInputStream(), CollectorDefinition.class);
                registry.put(def.getId(), def);
            }
            
            if (registry.isEmpty()) {
                throw new IllegalStateException("No collector definitions found in classpath:collectors-registry/");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load collector registry", e);
        }
    }
    
    public List<com.platform.uop.collector.model.CollectorDefinition> getAll() {
        return new ArrayList<>(registry.values());
    }
    
    public com.platform.uop.collector.model.CollectorDefinition get(String id) {
        return registry.get(id);
    }
}