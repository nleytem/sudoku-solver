# Sudoku Solver

This project is a web-based Sudoku solver that uses Optical Character Recognition (OCR) to read a Sudoku puzzle from an image, solves it using a backtracking algorithm, and displays the solution.

## Features

-   **Web Interface:** Drag-and-drop or upload a Sudoku image file.
-   **Image Processing:** Automatically detects the Sudoku grid, isolates the cells, and cleans the digit images for OCR.
-   **OCR:** Uses Tesseract to recognize the digits in the grid.
-   **Solver:** Employs a backtracking algorithm to find the solution to the puzzle.
-   **Solution Display:** Renders the solved puzzle back to the user.

## Requirements

-   JDK 25 or later
-   Gradle 8.0 or later
-   An internet connection (for downloading dependencies)

## How to Run Locally

1.  **Clone the repository:**
    ```bash
    git clone <repository-url>
    cd sudoku-solver
    ```

2.  **Download Tesseract Training Data:**
    The application will automatically download the necessary `eng.traineddata` file and place it in a `tessdata` directory in the project root. No manual action is required, but an internet connection is necessary on the first run.

3.  **Run the application:**
    Use the provided Gradle wrapper to run the application.
    ```bash
    ./gradlew run
    ```
    The server will start on `http://localhost:8080`.

4.  **Use the application:**
    -   Open a web browser and navigate to `http://localhost:8080`.
    -   Drag and drop a Sudoku image onto the drop zone, or click to open the file selector.
    -   The solved Sudoku puzzle will be displayed on the page.

## How It Works

1.  **Image Upload:** The user uploads an image through the web interface.
2.  **Grid Detection:** The server uses OpenCV to find the largest rectangular contour in the image, which is assumed to be the Sudoku grid.
3.  **Perspective Correction:** The detected grid is warped into a flat, square image to correct for any perspective distortion.
4.  **Cell Extraction:** The square grid is divided into an 81-cell grid.
5.  **Digit Recognition:** Each cell is individually processed:
    -   The image is converted to grayscale and a median blur is applied to reduce noise.
    -   Otsu's binarization is used to create a clean black-and-white image of the digit.
    -   A check is performed to identify and skip empty cells.
    -   Tesseract OCR is used to recognize the digit in the cell.
6.  **Backtracking Solver:** The recognized grid of numbers is passed to a backtracking algorithm that finds a valid solution.
7.  **Render Solution:** The solution numbers are drawn onto the warped grid image, which is then sent back to the browser to be displayed to the user.
