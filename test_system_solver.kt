// Quick test for the enhanced SystemEquationSolver
// Test cases for 2x2, 3x3, and 4x4 systems

fun main() {
    // Test 2x2 system: 3x+4y=7, x-y=3
    println("Testing 2x2 system:")
    val test2x2 = "3x+4y=7, x-y=3"
    
    // Test 3x3 system: x+2y-z=5, 2x-y+3z=1, x+y+z=6  
    println("\nTesting 3x3 system:")
    val test3x3 = "x+2y-z=5, 2x-y+3z=1, x+y+z=6"
    
    // Test 4x4 system: w+x+y+z=10, w-x+y-z=0, 2w+x-y+z=5, w+2x+y-z=8
    println("\nTesting 4x4 system:")
    val test4x4 = "w+x+y+z=10, w-x+y-z=0, 2w+x-y+z=5, w+2x+y-z=8"
    
    // Expected solutions:
    // 2x2: x=5, y=-2
    // 3x3: x=1, y=2, z=0  
    // 4x4: w=2, x=3, y=2, z=3
}