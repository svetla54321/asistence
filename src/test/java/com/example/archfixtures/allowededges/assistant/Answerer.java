package com.example.archfixtures.allowededges.assistant;

import com.example.archfixtures.allowededges.llm.Port;
import com.example.archfixtures.allowededges.retrieval.Retriever;
import com.example.archfixtures.allowededges.tools.Lookup;

public class Answerer {
    Retriever retriever = new Retriever();
    Port port = new Port();
    Lookup lookup = new Lookup();
}
