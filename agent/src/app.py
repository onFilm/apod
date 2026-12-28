import streamlit as st
from agent import APODAgent

st.set_page_config(page_title="APOD Agent", page_icon="🌌", layout="wide")

st.title("🌌 APOD Agent")
st.caption("Ask for APOD pictures: '10 recent APODs', 'search milky way', 'APOD on 15-03-2024'")

if "agent" not in st.session_state:
    st.session_state.agent = APODAgent()
if "messages" not in st.session_state:
    st.session_state.messages = []

for msg in st.session_state.messages:
    with st.chat_message(msg["role"]):
        st.markdown(msg["content"])

if prompt := st.chat_input("Ask about APOD pictures..."):
    st.session_state.messages.append({"role": "user", "content": prompt})
    with st.chat_message("user"):
        st.markdown(prompt)
    
    with st.chat_message("assistant"):
        result = st.session_state.agent.query(prompt)
        
        if result["success"]:
            response = f"✅ Found {result['count']} result(s)\n\n"
            for i, r in enumerate(result["results"], 1):
                response += f"**{i}. {r['title']}** ({r['date']})\n"
                response += f"{r['explanation']}\n"
                if r.get('url'):
                    response += f"![Image]({r['url']})\n\n"
            st.markdown(response)
        elif result.get("clarification"):
            st.warning(f"❓ {result['question']}")
        else:
            st.error(f"❌ {result['error']}")
    
    st.session_state.messages.append({"role": "assistant", "content": result})

if st.button("🗑️ Clear Memory"):
    st.session_state.agent.clear_history()
    st.session_state.messages = []
    st.rerun()