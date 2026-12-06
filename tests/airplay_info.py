# Sends the same first request an iPhone sends to an AirPlay receiver (GET /info over RTSP)
# and saves the reply. Usage: airplay_info.py <out-file>
import socket, sys
s = socket.create_connection(("127.0.0.1", 7000), timeout=10)
s.sendall(b"GET /info RTSP/1.0\r\nCSeq: 0\r\nUser-Agent: AirPlay/600.8.41\r\nX-Apple-ProtocolVersion: 1\r\n\r\n")
data = b""
try:
    while True:
        chunk = s.recv(65536)
        if not chunk:
            break
        data += chunk
        if b"\r\n\r\n" in data:
            head, _, body = data.partition(b"\r\n\r\n")
            n = 0
            for line in head.split(b"\r\n"):
                if line.lower().startswith(b"content-length:"):
                    n = int(line.split(b":")[1])
            if len(body) >= n:
                break
except socket.timeout:
    pass
open(sys.argv[1], "wb").write(data)
print(data.split(b"\r\n")[0].decode(errors="replace"), len(data))
