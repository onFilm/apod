import os
import requests
from typing import Dict, Any, List, Optional
from dotenv import load_dotenv
from api_session import get_authenticated_session
from langchain_ollama import ChatOllama
from langchain_core.prompts import ChatPromptTemplate, MessagesPlaceholder
from langchain_core.output_parsers import JsonOutputParser
from langchain_core.messages import HumanMessage, AIMessage, SystemMessage

load_dotenv()

API_BASE = os.getenv("API_BASE", "http://localhost:8080/api/v1")

llm = ChatOllama(model="llama3.1", temperature=0)

SYSTEM_PROMPT = """You are an intelligent APOD (Astronomy Picture of the Day) assistant.
You have access to these tools:

1. GET /apod?date=dd-mm-yyyy
   - Use when user asks for SPECIFIC date (e.g., "APOD on 15-03-2024")
   
2. GET /apods?_sort=&_order=&_size=&_offset&q=
   - Use for: recent pictures, search queries, paginated lists, sorted results

Your job:
- Extract: search_term, size, sort_field, sort_order, date, offset
- Choose the RIGHT endpoint (/apod vs /apods)
- Return JSON with:
{{
  "endpoint": "apod" or "apods",
  "params": {{ ... }},
  "intent": "search" | "recent" | "specific_date" | "paginated"
}}

Default values:
- size: 10
- sort_field: "date" (if sorting mentioned)
- sort_order: "desc" (most recent first)
- offset: 0

If query is ambiguous, set intent to "clarification_needed" and include "clarification_question".
"""

prompt = ChatPromptTemplate.from_messages([
    ("system", SYSTEM_PROMPT),
    MessagesPlaceholder(variable_name="history"),
    ("human", "{user_query}")
])

parser = JsonOutputParser()
chain = prompt | llm | parser

class APODAgent:
    def __init__(self):
        self.history: List[Dict[str, Any]] = []
        self.last_results: Optional[List] = None
        self.last_search_params: Optional[Dict] = None
        self.session = get_authenticated_session()
    
    def call_apod_single(self, date: str) -> Dict:
        """Call /apod?date=..."""
        url = f"{API_BASE}/apod"
        print(f"🌍 [LOG] Making GET request to {url} with date={date}")
        response = self.session.get(url, params={"date": date}, timeout=10)
        response.raise_for_status()
        return response.json()
    
    def call_apods_list(self, params: Dict) -> Dict:
        """Call /apods with pagination/search/sort"""
        url = f"{API_BASE}/apods"
        print(f"🌍 [LOG] Making GET request to {url} with params={params}")
        response = self.session.get(url, params=params, timeout=10)
        response.raise_for_status()
        return response.json()
    
    def format_results(self, data: Any, intent: str) -> List[Dict]:
        """Format API response into user-friendly output"""
        if isinstance(data, dict):
            # Single APOD (from /apod)
            return [{
                "type": "single",
                "title": data.get("title", "Unknown"),
                "date": data.get("date", "Unknown"),
                "explanation": data.get("explanation", "")[:200] + "..." if len(data.get("explanation", "")) > 200 else data.get("explanation", ""),
                "url": data.get("url", ""),
                "hdurl": data.get("hdurl", ""),
                "media_type": data.get("media_type", "image")
            }]
        elif isinstance(data, list):
            # Multiple APODs (from /apods)
            formatted = []
            for item in data:
                formatted.append({
                    "type": "multiple",
                    "title": item.get("title", "Unknown"),
                    "date": item.get("date", "Unknown"),
                    "explanation": item.get("explanation", "")[:150] + "..." if len(item.get("explanation", "")) > 150 else item.get("explanation", ""),
                    "url": item.get("url", ""),
                    "hdurl": item.get("hdurl", ""),
                    "media_type": item.get("media_type", "image")
                })
            return formatted
        return []
    
    def query(self, user_query: str, use_memory: bool = True) -> Dict[str, Any]:
        """Main query method with memory and error handling"""
        
        # Build conversation history
        messages_history = []
        if use_memory and self.history:
            for msg in self.history[-10:]:  # Last 10 messages
                if msg["role"] == "user":
                    messages_history.append(HumanMessage(content=msg["content"]))
                else:
                    messages_history.append(AIMessage(content=msg["content"]))
        
        try:
            # Get structured output from LLM
            structured = chain.invoke({
                "user_query": user_query,
                "history": messages_history
            })
        except Exception as e:
            return {
                "success": False,
                "error": f"LLM parsing failed: {str(e)}",
                "suggestion": "Please rephrase your query (e.g., 'show 10 recent APODs' or 'search for milky way')"
            }
        
        intent = structured.get("intent", "unknown")
        
        if intent == "clarification_needed":
            return {
                "success": False,
                "clarification": True,
                "question": structured.get("clarification_question", "Could you clarify what you're looking for?")
            }
        
        endpoint = structured.get("endpoint")
        params = structured.get("params", {})
        
        # Call appropriate API
        try:
            if endpoint == "apod":
                date = params.get("date")
                if not date:
                    return {"success": False, "error": "No date provided for /apod endpoint"}
                data = self.call_apod_single(date)
                formatted = self.format_results(data, "specific_date")
            else:
                # /apods endpoint
                data = self.call_apods_list(params)
                formatted = self.format_results(data, intent)
            
            # Store in memory
            self.last_results = formatted
            self.last_search_params = params
            if use_memory:
                self.history.append({"role": "user", "content": user_query})
                self.history.append({"role": "assistant", "content": f"Found {len(formatted)} results"})
            
            return {
                "success": True,
                "intent": intent,
                "count": len(formatted),
                "results": formatted,
                "params_used": params
            }
        
        except requests.exceptions.RequestException as e:
            return {
                "success": False,
                "error": f"API call failed: {str(e)}",
                "suggestion": "Make sure your Spring Boot backend is running on localhost:8080"
            }
    
    def get_more(self, offset: int = 10) -> Dict[str, Any]:
        """Get more results from last search (pagination)"""
        if not self.last_search_params or not self.last_results:
            return {
                "success": False,
                "error": "No previous search to continue from"
            }
        
        new_params = self.last_search_params.copy()
        new_params["_offset"] = offset
        
        try:
            data = self.call_apods_list(new_params)
            formatted = self.format_results(data, "paginated")
            self.last_results = formatted
            return {
                "success": True,
                "intent": "paginated",
                "count": len(formatted),
                "results": formatted,
                "offset": offset
            }
        except Exception as e:
            return {"success": False, "error": str(e)}
    
    def clear_history(self):
        """Clear conversation memory"""
        self.history = []
        self.last_results = None
        self.last_search_params = None


# Simple CLI interface
if __name__ == "__main__":
    agent = APODAgent()
    print("🌌 APOD Agent (Enhanced) running!")
    print("Commands: 'more' (next page), 'clear' (clear memory), 'quit'")
    print()
    
    while True:
        try:
            query = input("You: ").strip()
            if query.lower() in ["quit", "exit", "q"]:
                break
            elif query.lower() == "more":
                result = agent.get_more(offset=(len(agent.last_results) if agent.last_results else 0))
            elif query.lower() == "clear":
                agent.clear_history()
                print("✓ Memory cleared")
                continue
            elif not query:
                continue
            
            result = agent.query(query)
            
            if result["success"]:
                print(f"\n✓ Found {result['count']} result(s) (intent: {result['intent']})")
                for i, r in enumerate(result["results"], 1):
                    print(f"\n{i}. {r['title']} ({r['date']})")
                    print(f"   {r['explanation']}")
                    if r.get('url'):
                        print(f"   📷 Image: {r['url']}")
            elif result.get("clarification"):
                print(f"\n❓ {result['question']}")
            else:
                print(f"\n❌ Error: {result['error']}")
                if result.get("suggestion"):
                    print(f"💡 {result['suggestion']}")
            
            print("\n" + "-"*60 + "\n")
        
        except KeyboardInterrupt:
            break
        except Exception as e:
            print(f"\n❌ Unexpected error: {e}")