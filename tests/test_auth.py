import requests
response = requests.get('http://localhost:8080/api/v1/authenticate')
print('Headers:', response.headers)
print('Cookies:', response.cookies.get_dict())
print('Body:', response.text)
