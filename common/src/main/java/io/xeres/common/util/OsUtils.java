/*
 * Copyright (c) 2024-2026 by David Gerber - https://zapek.com
 *
 * This file is part of Xeres.
 *
 * Xeres is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Xeres is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Xeres.  If not, see <http://www.gnu.org/licenses/>.
 */

package io.xeres.common.util;

import io.xeres.common.AppName;
import net.harawata.appdirs.AppDirsFactory;
import org.apache.commons.lang3.SystemUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.system.ApplicationHome;

import java.awt.*;
import java.io.*;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import static java.util.regex.Pattern.CASE_INSENSITIVE;

public final class OsUtils
{
	private static final Logger log = LoggerFactory.getLogger(OsUtils.class);

	private static final String PORTABLE_MARKER = "Portable";
	private static final String CASE_FILE_PREFIX = "XeresFileSystemCaseDetectorFile";
	private static final String CASE_FILE_EXTENSION = "tmp";
	private static final String LOG_FILE_NAME = "xeres.log";

	private static final Pattern INVALID_WINDOWS_FILE_CHARS = Pattern.compile("([\\\\/:*?\"<>|\\p{Cntrl}]|^nul$)", CASE_INSENSITIVE);
	private static final Pattern INVALID_LINUX_FILE_CHARS = Pattern.compile("[\\x00/]");
	private static final Pattern INVALID_MACOS_FILE_CHARS = Pattern.compile("[:/]");

	private OsUtils()
	{
		throw new UnsupportedOperationException("Utility class");
	}

	/// Checks if a file system is case-sensitive.
	///
	/// @param path the directory path in the filesystem hierarchy. The location must be writable.
	/// @return true if case-sensitive
	public static boolean isFileSystemCaseSensitive(Path path)
	{
		Objects.requireNonNull(path);
		Path lowerFile;
		Path upperFile = null;
		try
		{
			lowerFile = createFileSystemDetectionFile(path, false);
		}
		catch (IOException e)
		{
			log.warn("Couldn't write file for filesystem case detection: {}, using OS guess workaround", e.getMessage());
			return isOsCaseSensitive();
		}

		try
		{
			upperFile = createFileSystemDetectionFile(path, true);
		}
		catch (FileAlreadyExistsException _)
		{
			return false;
		}
		catch (IOException e)
		{
			log.error("Couldn't write second file for filesystem case detection: {}, shouldn't happen but using OS guess workaround anyway", e.getMessage());
			return isOsCaseSensitive();
		}
		finally
		{
			try
			{
				if (lowerFile != null)
				{
					Files.deleteIfExists(lowerFile);
				}
				if (upperFile != null)
				{
					Files.deleteIfExists(upperFile);
				}
			}
			catch (IOException e)
			{
				log.error("Error while deleting filesystem detection files: {}", e.getMessage());
			}
		}
		return true;
	}

	/// Executes a shell command and its arguments, for example:
	///
	/// `
	/// shellExecute("ls", "-al");
	/// `
	///
	/// @param args the command and its arguments
	/// @return the resulting output, line by line (with a `\\n` separator at the end of each line), or a string starting with "Error: " and the message.
	public static String shellExecute(String... args)
	{
		var sb = new StringBuilder();
		try
		{
			var processBuilder = new ProcessBuilder(args);
			var process = processBuilder.start();
			try (var reader = new BufferedReader(new InputStreamReader(process.getInputStream())))
			{
				String line;
				while ((line = reader.readLine()) != null)
				{
					sb.append(line).append("\n");
				}
			}
		}
		catch (IOException e)
		{
			return "Error: " + e.getMessage();
		}
		return sb.toString();
	}

	/// Executes a shell command and its arguments, asynchronously.
	///
	/// @param args the command and its arguments
	public static void shellExecuteAsync(String... args)
	{
		try
		{
			var processBuilder = new ProcessBuilder(args);
			processBuilder.redirectOutput(Redirect.DISCARD);
			processBuilder.redirectError(Redirect.DISCARD);

			processBuilder.start();
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/// Executes a shell command with elevations, asynchronously.
	///
	/// Note: this only works on Windows.
	///
	/// @param executable the command
	public static void shellExecuteAsyncWithElevation(String executable)
	{
		if (!SystemUtils.IS_OS_WINDOWS)
		{
			log.warn("Running an executable with elevations is not supported on non-Windows OSes");
			return;
		}

		try
		{
			String command = "Start-Process -FilePath '" + executable.replace("'", "''") + "' -Verb RunAs";
			var processBuilder = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", command);
			processBuilder.redirectOutput(Redirect.DISCARD);
			processBuilder.redirectError(Redirect.DISCARD);

			processBuilder.start();
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/// Opens a file like if it was launched from a graphical shell (for example, by double-clicking on it).
	///
	/// @param file the file to open
	/// @throws IllegalStateException if the file doesn't exist, or the OS has troubles launching it
	/// @throws IllegalArgumentException if the file is not a file (a directory, etc...)
	public static void shellOpen(File file)
	{
		Objects.requireNonNull(file);
		if (!file.exists())
		{
			throw new IllegalStateException("Couldn't open the file " + file + " because it doesn't exist");
		}

		if (!file.isFile())
		{
			throw new IllegalArgumentException(file + " is not a file");
		}

		// Since JDK 25.0.2, Desktop.getDesktop().open() no longer works with executables on Windows.
		// See https://github.com/openjdk/jdk/commit/eddbd359654cf6e2a437367461231ba37ee76918#r185592597 and
		// https://learn.microsoft.com/en-us/windows/win32/api/winsafer/nf-winsafer-saferiisexecutablefiletype
		if (isExecutable(file.getName()))
		{
			shellExecuteAsyncWithElevation(file.getAbsolutePath());
		}
		else
		{
			if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
			{
				throw new IllegalStateException("Desktop is not supported");
			}

			try
			{
				Desktop.getDesktop().open(file); // XXX: not well tested on Linux and macOS, especially regarding executables
			}
			catch (IOException | UnsupportedOperationException e)
			{
				throw new IllegalStateException("Couldn't open the file " + file + ": " + e.getMessage());
			}
		}
	}

	/// Opens the folder with the file selected.
	///
	/// @param file the file to show in the folder
	/// @throws IllegalStateException if the file doesn't exist, or the OS has troubles launching a file browser
	public static void showInFolder(File file)
	{
		Objects.requireNonNull(file);
		if (!file.exists())
		{
			throw new IllegalStateException("Couldn't show the folder of the file " + file + " because the later doesn't exist");
		}

		try
		{
			Desktop.getDesktop().browseFileDirectory(file);
		}
		catch (UnsupportedOperationException e)
		{
			if (SystemUtils.IS_OS_WINDOWS)
			{
				try
				{
					new ProcessBuilder("explorer.exe", "/select,", file.getCanonicalPath()).start();
				}
				catch (IOException ex)
				{
					throw new IllegalStateException("Couldn't show the folder of the file " + file + ": " + ex.getMessage());
				}
			}
			else
			{
				throw new IllegalStateException("Couldn't show the folder of the file " + file + ": " + e.getMessage());
			}
		}
	}

	/// Opens the directory in the file explorer and lists its content
	///
	/// @param directory the directory
	public static void showFolder(File directory)
	{
		Objects.requireNonNull(directory);
		if (!directory.exists())
		{
			throw new IllegalStateException("Couldn't show the folder " + directory + " because it doesn't exist");
		}

		if (!directory.isDirectory())
		{
			throw new IllegalStateException("Couldn't show the folder " + directory + " because it is not a directory");
		}

		try
		{
			Desktop.getDesktop().browseFileDirectory(directory); // This is not exactly what we want
		}
		catch (UnsupportedOperationException e)
		{
			if (SystemUtils.IS_OS_WINDOWS)
			{
				try
				{
					new ProcessBuilder("explorer.exe", directory.getCanonicalPath()).start();
				}
				catch (IOException ex)
				{
					throw new IllegalStateException("Couldn't show the folder " + directory + ": " + ex.getMessage());
				}
			}
			else
			{
				throw new IllegalStateException("Couldn't show the folder " + directory + ": " + e.getMessage());
			}
		}
	}

	/// Sanitizes a file name. Replaces non-valid characters by '\_'.
	///
	/// @param fileName the file name to sanitize
	/// @return a sanitized version of the file name, or the original one if there's nothing to sanitize
	public static String sanitizeFileName(String fileName)
	{
		Objects.requireNonNull(fileName);
		if (SystemUtils.IS_OS_WINDOWS)
		{
			// Any Unicode except control characters, \, /, :, *, ?, ", <, >, | and no spaces at the beginning
			// or the end. The Win32 API automatically removes a single period at the end.
			// Forget about the "invalids" CON, AUX, COM1...9, LPT1...9. Those are only restricted in a cmd.exe or by explorer.exe, but they are valid
			// file names (you can create them with PowerShell, for example). Only NUL is restricted.
			return INVALID_WINDOWS_FILE_CHARS.matcher(fileName).replaceAll("_").trim();
		}
		else if (SystemUtils.IS_OS_MAC)
		{
			// macOS is : and /
			return INVALID_MACOS_FILE_CHARS.matcher(fileName).replaceAll("_");
		}
		else // Assume the rest is Linux
		{
			// Linux is NUL and /
			return INVALID_LINUX_FILE_CHARS.matcher(fileName).replaceAll("_");
		}
	}

	private static Path createFileSystemDetectionFile(Path path, boolean upperCase) throws IOException
	{
		var file = path.toFile();
		var pid = ProcessHandle.current().pid();
		var pathCaseFile = Path.of((upperCase ? CASE_FILE_PREFIX.toUpperCase(Locale.ROOT) : CASE_FILE_PREFIX.toLowerCase(Locale.ROOT)) + "_" + pid + "." + CASE_FILE_EXTENSION);

		if (file.isDirectory())
		{
			return Files.createFile(path.resolve(pathCaseFile));
		}
		else if (file.isFile())
		{
			return Files.createFile(path.resolveSibling(pathCaseFile));
		}
		else
		{
			throw new IllegalStateException("Created path is not a directory nor a file");
		}
	}

	private static boolean isOsCaseSensitive()
	{
		if (SystemUtils.IS_OS_LINUX)
		{
			return true;
		}
		else if (SystemUtils.IS_OS_MAC)
		{
			return false;
		}
		else if (SystemUtils.IS_OS_WINDOWS)
		{
			return false;
		}
		else
		{
			throw new IllegalArgumentException("OS is unsupported");
		}
	}

	/// Sets the security level of the file. This currently only works on Windows.
	///
	/// @param path    the path of the file
	/// @param trusted if true, the security zone is set to Trusted Site Zone, otherwise it's set to Internet Zone
	public static void setFileSecurity(Path path, boolean trusted)
	{
		Objects.requireNonNull(path);
		if (SystemUtils.IS_OS_WINDOWS)
		{
			try (var ads = new RandomAccessFile(path + ":Zone.Identifier", "rw")) // We can't use Path.of() here as it won't accept the ':'
			{
				byte[] data = ("[ZoneTransfer]\r\nZoneId=" + (trusted ? "2" : "3") + "\r\nHostUrl=about:internet\r\n").getBytes();
				ads.write(data);
			}
			catch (IOException e)
			{
				log.warn("Couldn't set security zone of file {}: {}", path, e.getMessage());
			}
		}
	}

	/// Sets the visibility of the file.
	///
	/// Note: only works on Windows.
	///
	/// @param path    the path of the file
	/// @param visible true if the file must be visible (default when creating new files), false otherwise
	public static void setFileVisible(Path path, boolean visible)
	{
		if (SystemUtils.IS_OS_WINDOWS)
		{
			try
			{
				Files.setAttribute(path, "dos:hidden", !visible);
			}
			catch (IOException e)
			{
				log.warn("Couldn't set the visibility of file at {}: {}", path, e.getMessage());
			}
		}
	}

	/// Gets the application home.
	///
	/// @return the path where the application is installed
	public static Path getApplicationHome()
	{
		var home = new ApplicationHome(OsUtils.class);
		return home.getPath().toAbsolutePath();
	}

	/// Gets the OS system cache directory of the app.
	///
	/// @return the cache directory
	public static Path getCacheDir()
	{
		return Path.of(AppDirsFactory.getInstance().getUserCacheDir(AppName.NAME, null, null));
	}

	/// Gets the OS data directory of the app.
	///
	/// @return the data directory
	public static Path getDataDir()
	{
		return Path.of(AppDirsFactory.getInstance().getUserDataDir(AppName.NAME, null, null, true));
	}

	/// Gets the OS download directory of the app.
	///
	/// @return the download directory
	public static Path getDownloadDir()
	{
		return Path.of(AppDirsFactory.getInstance().getUserDownloadsDir(null, null, null));
	}

	/// Gets the location of the log file.
	///
	/// @return the location of the logfile
	public static Path getLogFile()
	{
		if (isInstalled())
		{
			return Path.of(OsUtils.getDataDir().toString(), "Logs", LOG_FILE_NAME);
		}
		else
		{
			// Assumes we're in portable mode and from CurrentDir
			return Path.of(LOG_FILE_NAME);
		}
	}

	/// Checks if we're installed in the system and not in portable mode.
	///
	/// @return true if we were installed into the system
	public static boolean isInstalled()
	{
		var appPath = System.getProperty("jpackage.app-path"); // Present when jpackaged
		return appPath != null && !appPath.isEmpty() && getPortableMarker().isEmpty();
	}

	/// Gets the portable marker file path. This is an empty file that only exists
	/// within portable installations.
	///
	/// @return the marker path if running in portable mode
	public static Optional<Path> getPortableMarker()
	{
		var path = Path.of(PORTABLE_MARKER);
		return Files.exists(path) ? Optional.of(path) : Optional.empty();
	}

	private static boolean isExecutable(String name)
	{
		if (SystemUtils.IS_OS_WINDOWS)
		{
			return name.toLowerCase(Locale.ROOT).endsWith(".exe") || name.endsWith(".msi");
		}
		return false;
	}
}

