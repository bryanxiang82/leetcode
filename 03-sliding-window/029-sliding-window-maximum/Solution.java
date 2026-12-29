// 239. Sliding Window Maximum
// https://leetcode.com/problems/sliding-window-maximum/

import java.util.*;
/**
 * 给你一个整数数组 nums，有一个大小为 k 的滑动窗口从数组的最左侧移动到数组的最右侧。你只可以看到在滑动窗口内的 k 个数字。滑动窗口每次只向右移动一位。
 * Solution
 */
// Example 1:
// Input: nums = [1,3,-1,-3,5,3,6,7], k = 3
// Output: [3,3,5,5,6,7]
// Explanation: 
// Window position                Max
// ---------------               -----
// [1  3  -1] -3  5  3  6  7       3
//  1 [3  -1  -3] 5  3  6  7       3
//  1  3 [-1  -3  5] 3  6  7       5
//  1  3  -1 [-3  5  3] 6  7       5
//  1  3  -1  -3 [5  3  6] 7       6
//  1  3  -1  -3  5 [3  6  7]      7
// Example 2:
// Input: nums = [1], k = 1
// Output: [1]
// Example 3:
// Input: nums = [1,-1], k = 1
// Output: [1,-1]
// Explanation: 
// Window position                Max
// ---------------               -----
// [1  -1]                       1
//  1 [-1]                       1
// Example 4:
// Input: nums = [9,11,8,5,7,4,8,1,3,1,0], k = 3
// Output: [11,11,8,8,8,8,8,3,3,1,0]
// Explanation: 
// Window position                Max
// ---------------               -----
// [9  11  8]  5  7  4  8  1  3  1  0       11
//  9 [11  8  5]  7  4  8  1  3  1  0       11
//  9  11 [8  5  7]  4  8  1  3  1  0       8
//  9  11  8 [5  7  4]  8  1  3  1  0       8
//  9  11  8  5 [7  4  8]  1  3  1  0       8
//  9  11  8  5  7 [4  8  1]  3  1  0       8
//  9  11  8  5  7  4 [8  1  3]  1  0       8
//  9  11  8  5  7  4  8 [1  3  1]  0       3
//  9  11  8  5  7  4  8  1 [3  1  0]      3
// Example 5:
// Input: nums = [4,2,12,11,-5], k = 3
// Output: [12,12,12,11]
// Explanation: 
// Window position                Max
// ---------------               -----
// [4  2  12]  -5                  12
//  4 [2  12  -5]                 12
//  4  2 [12  -5]                 12
//  4  2  12 [-5]                 12
// Example 6:
// Input: nums = [4,-2], k = 2
// Output: [4]
// Explanation: 
// Window position                Max
public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {1,3,-1,-3,5,3,6,7,9};
        int k = 3;
        int[] result = s.maxSlidingWindow(nums, k);
        System.out.println(Arrays.toString(result));

    }
    // Window position                Max
// ---------------               -----
// [1  3  -1] -3  5  3  6  7       3
//  1 [3  -1  -3] 5  3  6  7       3
//  1  3 [-1  -3  5] 3  6  7       5
//  1  3  -1 [-3  5  3] 6  7       5
//  1  3  -1  -3 [5  3  6] 7       6
//  1  3  -1  -3  5 [3  6  7]      7
    public int[] maxSlidingWindow(int[] nums, int k) {
        int[] result = new int[nums.length - k + 1];
        Deque<Integer> dq = new ArrayDeque<>(); // stores indices in decreasing order of nums[idx]

        for (int i = 0; i < nums.length; i++) {
            // 1. Remove index at the front if it is outside the current window [i - k + 1, i]

            while (!dq.isEmpty() && dq.peekFirst() <= i -k) {
                dq.removeFirst();
            }
            // 2. Remove indices from the back whose values are <= nums[i]
            while(!dq.isEmpty() && nums[dq.peekLast()] < nums[i]) {
                dq.removeLast();
            }
            // 3. Add current index to the back
            dq.pollLast();
           

            // 4. Once the first window is full (i >= k - 1), record the max (at the front)
            if(i >= k-1) {
                result[i - k + 1] = nums[dq.peekFirst()];
            }
        }
        return result;
    }
}
