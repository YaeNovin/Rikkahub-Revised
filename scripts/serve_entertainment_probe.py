"""Serve the generated local-only entertainment evaluation gallery."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import argparse
import json

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/entertainment-eval-20261203'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port',type=int,default=0)
    args=parser.parse_args()
    assert (OUT/'demo.html').exists() and (OUT/'node-results.json').exists()
    server=ThreadingHTTPServer(('127.0.0.1',args.port),partial(SimpleHTTPRequestHandler,directory=str(OUT)))
    url=f'http://127.0.0.1:{server.server_address[1]}/'
    (OUT/'preview-server.json').write_text(json.dumps({'url':url})+'\n',encoding='utf-8')
    print(url,flush=True)
    try:server.serve_forever()
    except KeyboardInterrupt:pass
    finally:server.server_close()

if __name__=='__main__':main()
