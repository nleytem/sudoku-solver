package com.sudokuSolver

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.html.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.callloging.CallLogging
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.html.*
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0") {
        install(CallLogging)
        install(ContentNegotiation) {
            json()
        }
        install(StatusPages) {
            exception<Throwable> { call, cause ->
                call.respondText(text = "500: ${cause.message}", status = HttpStatusCode.InternalServerError)
            }
        }

        routing {
            get("/") {
                call.respondHtml {
                    head {
                        title("Sudoku Solver")
                        style {
                            unsafe {
                                +"""
                                    body { font-family: 'Inter', sans-serif; background-color: #1a1a1a; color: white; display: flex; flex-direction: column; align-items: center; justify-content: center; height: 100vh; margin: 0; }
                                    .container { background: #2d2d2d; padding: 2rem; border-radius: 1rem; box-shadow: 0 10px 30px rgba(0,0,0,0.5); text-align: center; max-width: 500px; width: 100%; }
                                    h1 { color: #4CAF50; margin-bottom: 1.5rem; }
                                    .drop-zone { border: 2px dashed #4CAF50; padding: 3rem; border-radius: 0.5rem; cursor: pointer; transition: background 0.3s; }
                                    .drop-zone:hover { background: #3d3d3d; }
                                    .drop-zone.over { background: #4caf5022; }
                                    #preview { margin-top: 1.5rem; max-width: 100%; border-radius: 0.5rem; display: none; }
                                    #loading { display: none; margin-top: 1rem; color: #ffeb3b; }
                                    #result { margin-top: 1.5rem; }
                                    #result img { max-width: 100%; border-radius: 0.5rem; border: 4px solid #4CAF50; }
                                    button { background: #4CAF50; color: white; border: none; padding: 0.75rem 1.5rem; border-radius: 0.5rem; cursor: pointer; font-weight: bold; margin-top: 1rem; }
                                    button:disabled { background: #666; cursor: not-allowed; }
                                """
                            }
                        }
                    }
                    body {
                        div("container") {
                            h1 { +"Sudoku AI Solver" }
                            p { +"Upload or drag & drop a Sudoku image" }
                            div("drop-zone") {
                                id = "drop-zone"
                                +"Click or drop image here"
                            }
                            input(type = InputType.file) {
                                id = "file-input"
                                style = "display: none"
                                accept = "image/*"
                            }
                            img { id = "preview" }
                            div {
                                id = "loading"
                                +"Solving... Please wait..."
                            }
                            div { id = "result" }
                        }
                        script {
                            unsafe {
                                +"""
                                    const dropZone = document.getElementById('drop-zone');
                                    const fileInput = document.getElementById('file-input');
                                    const preview = document.getElementById('preview');
                                    const resultDiv = document.getElementById('result');
                                    const loading = document.getElementById('loading');

                                    dropZone.onclick = () => fileInput.click();

                                    dropZone.ondragover = (e) => { e.preventDefault(); dropZone.classList.add('over'); };
                                    dropZone.ondragleave = () => dropZone.classList.remove('over');
                                    dropZone.ondrop = (e) => {
                                        e.preventDefault();
                                        dropZone.classList.remove('over');
                                        const file = e.dataTransfer.files[0];
                                        handleFile(file);
                                    };

                                    fileInput.onchange = (e) => handleFile(e.target.files[0]);

                                    function handleFile(file) {
                                        if (!file || !file.type.startsWith('image/')) return;
                                        
                                        const reader = new FileReader();
                                        reader.onload = (e) => {
                                            preview.src = e.target.result;
                                            preview.style.display = 'block';
                                            solveImage(file);
                                        };
                                        reader.readAsDataURL(file);
                                    }

                                    async function solveImage(file) {
                                        const formData = new FormData();
                                        formData.append('image', file);

                                        loading.style.display = 'block';
                                        resultDiv.innerHTML = '';

                                        try {
                                            const response = await fetch('/solve', {
                                                method: 'POST',
                                                body: formData
                                            });

                                            if (!response.ok) {
                                                const err = await response.text();
                                                throw new Error(err);
                                            }

                                            const blob = await response.blob();
                                            const url = URL.createObjectURL(blob);
                                            resultDiv.innerHTML = '<h3>Solved!</h3><img src="' + url + '">';
                                        } catch (e) {
                                            resultDiv.innerHTML = '<p style="color: #ff5252">Error: ' + e.message + '</p>';
                                        } finally {
                                            loading.style.display = 'none';
                                        }
                                    }
                                """
                            }
                        }
                    }
                }
            }

            post("/solve") {
                val multipart = call.receiveMultipart()
                var imageBytes: ByteArray? = null

                multipart.forEachPart { part ->
                    if (part is PartData.FileItem) {
                        imageBytes = part.streamProvider().readBytes()
                    }
                    part.dispose()
                }

                if (imageBytes != null) {
                    try {
                        val solvedImage = ImageProcessor.processAndSolve(imageBytes)
                        val baos = ByteArrayOutputStream()
                        ImageIO.write(solvedImage, "png", baos)
                        call.respondBytes(baos.toByteArray(), ContentType.Image.PNG)
                    } catch (e: UnsolvableSudokuException) {
                        call.respondText(e.message ?: "Unsolvable Sudoku", status = HttpStatusCode.BadRequest)
                    } catch (e: Exception) {
                        call.respondText(e.message ?: "Error processing image", status = HttpStatusCode.InternalServerError)
                    }
                } else {
                    call.respondText("No image uploaded", status = HttpStatusCode.BadRequest)
                }
            }
        }
    }.start(wait = true)
}
