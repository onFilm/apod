import os
import requests
from dotenv import load_dotenv

load_dotenv()

API_BASE = os.getenv("API_BASE", "http://localhost:8080/api/v1")

def get_authenticated_session() -> requests.Session:
    """Create a new session and authenticate with the backend to get the session-id cookie."""
    session = requests.Session()
    url = f"{API_BASE}/authenticate"
    print(f"🔐 [LOG] Authenticating with {url}...")
    try:
        response = session.get(url, timeout=10)
        response.raise_for_status()
        
        # The backend sets the 'session-id' cookie with the 'Secure' flag.
        # Since we're using HTTP (localhost), the requests library won't 
        # automatically send it back. We need to extract it and set it manually.
        session_id = response.cookies.get('session-id')
        if session_id:
            session.headers.update({'Cookie': f'session-id={session_id}'})
            print("✓ Authentication successful")
        else:
            print("⚠️ [WARNING] Authenticated, but no 'session-id' cookie received.")
            
    except requests.exceptions.RequestException as e:
        print(f"⚠️ [WARNING] Authentication failed: {e}")
        
    return session
