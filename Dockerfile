# Render.com Docker deployment for CampusEvent
FROM eclipse-temurin:17-jdk

# Install cloudflared is NOT needed; just copy the project
WORKDIR /app

# Copy everything into the container
COPY CampusEvent.java .
COPY web ./web
COPY data ./data

# Compile
RUN javac -d bin CampusEvent.java

# Render assigns the port via the PORT environment variable
ENV PORT=8080
EXPOSE 8080

# Start the server
CMD ["java", "-cp", "bin", "CampusEvent"]
