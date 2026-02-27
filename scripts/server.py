from fastapi import FastAPI, Request
from motor.motor_asyncio import AsyncIOMotorClient
from datetime import datetime

app = FastAPI()

# Setup MongoDB
client = AsyncIOMotorClient("mongodb://localhost:27017")
db = client.vibecheck_db

@app.post("/log")
async def receive_log(request: Request):
    data = await request.json()
    
    # Add a server-side timestamp
    data["received_at"] = datetime.utcnow().isoformat()
    
    # Save to MongoDB
    result = await db.logs.insert_one(data)
    
    print(f"Logged {data['type']} from {data['app']}: {data['content'][:50]}...")
    return {"status": "success", "id": str(result.inserted_id)}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8000)
