package com.fixcare.pos;

final class AiProvider {
    final String id;
    final String name;
    final String baseUrl;
    final String model;
    final String apiKey;

    AiProvider(String id, String name, String baseUrl, String model, String apiKey) {
        this.id = id;
        this.name = name;
        this.baseUrl = baseUrl;
        this.model = model;
        this.apiKey = apiKey;
    }
}
