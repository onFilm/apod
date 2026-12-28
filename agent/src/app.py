"""Streamlit web interface for the APOD Agent."""

import streamlit as st

from src.agent import APODAgent

st.set_page_config(page_title="APOD Agent", page_icon="🌌", layout="wide")

st.title("🌌 APOD Agent")
st.caption("Ask for APOD pictures: '6 recent APODs', 'search milky way', 'APOD on 2024-03-15'")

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
            lines = [f"Found {result['count']} result(s)\n"]
            for idx, item in enumerate(result["results"], 1):
                lines.append(f"**{idx}. {item['title']}** ({item['date']})")
                lines.append(item["explanation"])
                if item.get("url"):
                    lines.append(f"![Image]({item['url']})\n")
            rendered = "\n\n".join(lines)
            st.markdown(rendered)
        elif result.get("clarification"):
            rendered = result["question"]
            st.warning(rendered)
        else:
            rendered = result["error"]
            st.error(rendered)

    st.session_state.messages.append({"role": "assistant", "content": rendered})

if st.button("Clear Memory"):
    st.session_state.agent.clear_history()
    st.session_state.messages = []
    st.rerun()
