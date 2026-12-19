package com.example.engine

sealed class DownloadException(message: String, cause: Throwable? = null) : Exception(message, cause) {
  class InvalidUrlException(message: String) : DownloadException(message)
  class HttpErrorException(val statusCode: Int, message: String) : DownloadException(message)
  class RangeNotSupportedException(message: String) : DownloadException(message)
  class RangeNotSatisfiableException(message: String) : DownloadException(message)
  class InvalidContentRangeException(message: String) : DownloadException(message)
  class RemoteFileChangedException(message: String) : DownloadException(message)
  class InsufficientStorageException(message: String) : DownloadException(message)
  class FileMergeException(message: String, cause: Throwable? = null) : DownloadException(message, cause)
}
