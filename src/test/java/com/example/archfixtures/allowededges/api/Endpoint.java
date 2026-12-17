package com.example.archfixtures.allowededges.api;

import com.example.archfixtures.allowededges.assistant.Answerer;
import com.example.archfixtures.allowededges.ingestion.Importer;

public class Endpoint {
    Answerer answerer = new Answerer();
    Importer importer = new Importer();
}
