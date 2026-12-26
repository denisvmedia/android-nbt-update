# A stand-in for the head unit: its SSH server, its folders, and what the plug-in's loader does with an update.
# docker run -d --name nbt-headunit -p 3131:31 -p 8000:8000 <image>
FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends dropbear-bin openssh-server procps \
    && apt-get clean
COPY . /headunit
RUN bash /headunit/setup.sh
CMD ["/headunit/serve.sh"]
