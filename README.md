# APOD Agent

An intelligent agent that allows you to query Astronomy Pictures of the Day (APOD) using natural language. The application uses Langchain and Ollama to parse your requests and fetch the corresponding data from a backend API. It features both a Command Line Interface (CLI) and a Streamlit web interface.

## Prerequisites

Before running the application, ensure you have the following installed and running:

1. **Python 3.8+**
2. **Ollama**: Installed and running locally.
3. **Backend API**: A backend service (like a Spring Boot application) providing `/apod` and `/apods` endpoints. By default, the agent expects this to be running on `http://localhost:8080`.

## Installation

1. Clone or download this repository and navigate to the project directory:
   ```bash
   cd apod-agent
   ```

2. (Recommended) Create and activate a virtual environment:
   - **Windows:**
     ```bash
     python -m venv venv
     venv\Scripts\activate
     ```
   - **macOS/Linux:**
     ```bash
     python3 -m venv venv
     source venv/bin/activate
     ```

3. Install the required Python dependencies:
   ```bash
   pip install -r requirements.txt
   ```

4. Pull the required language model for Ollama:
   ```bash
   ollama pull llama3.1
   ```

## Configuration

By default, the agent connects to a backend API at `http://localhost:8080`. 
If your backend is running on a different port or host, create a `.env` file in the root directory of the project and set the `API_BASE` variable:

```env
API_BASE=http://localhost:8080
```

## Running the Application

Make sure your backend API and Ollama service are both running before starting the agent.

### Quick Start (Using Run Scripts)

The easiest way to start the application (Streamlit web interface) and ensure the correct Ollama model is downloaded is to use the included run scripts:

- **Windows (PowerShell):**
  ```powershell
  .\run.ps1
  ```
- **Windows (Command Prompt):**
  ```cmd
  run.bat
  ```

### Streamlit Web Interface (Manual)

To launch the interactive chat interface, run:
```bash
streamlit run src/app.py
```
This will start a local web server and open the application in your default web browser.

### Command Line Interface (CLI)

If you prefer to use the agent from your terminal, you can run:
```bash
python src/agent.py
```

### Example Queries
Once the application is running, you can ask things like:
- "Show me 10 recent APODs"
- "Search for milky way"
- "What was the APOD on 15-03-2024?"

If using the CLI, you can type `more` to get the next page of results, `clear` to clear the conversation memory, or `quit` to exit.
