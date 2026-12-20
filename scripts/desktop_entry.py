"""Entry point for the standalone desktop application."""

import logging

from gesture_ctrl.main import LOG_FILE, configure_logging, main

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        configure_logging()
        logging.getLogger(__name__).exception("Controller stopped unexpectedly")
        import tkinter as tk
        from tkinter import messagebox

        root = tk.Tk()
        root.withdraw()
        messagebox.showerror(
            "Air Gesture Controller",
            f"The controller stopped.\n\n{exc}\n\nLog: {LOG_FILE}",
            parent=root,
        )
        root.destroy()
