# Ensure ollama is running or at least the model is pulled
Write-Host "Pulling the llama3.1 model using Ollama..."
ollama pull llama3.1

# Start the application
Write-Host "Starting the application..."
python -m streamlit run src/app.py
